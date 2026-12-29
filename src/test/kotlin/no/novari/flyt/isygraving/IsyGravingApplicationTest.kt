package no.novari.flyt.isygraving

import com.sun.net.httpserver.HttpServer
import no.novari.flyt.gateway.instance.FileClient
import no.novari.flyt.gateway.instance.exception.FileUploadException
import no.novari.flyt.gateway.instance.kafka.InstanceErrorEventProducerService
import no.novari.flyt.gateway.instance.kafka.ReceivedInstanceEventProducerService
import no.novari.flyt.gateway.instance.model.File
import no.novari.flyt.isygraving.gateway.dispatch.ArchiveCaseClient
import no.novari.flyt.isygraving.gateway.dispatch.CaseDispatchService
import no.novari.flyt.isygraving.gateway.dispatch.DispatchContextService
import no.novari.flyt.isygraving.gateway.instance.CaseStatusService
import no.novari.flyt.isygraving.gateway.instance.mapping.MissingMainDocumentException
import no.novari.flyt.isygraving.gateway.instance.mapping.MultipleMainDocumentsException
import no.novari.flyt.isygraving.gateway.instance.model.CaseInstance
import no.novari.flyt.isygraving.gateway.instance.model.CaseStatus
import no.novari.flyt.isygraving.gateway.instance.model.JournalPostInstance
import no.novari.flyt.isygraving.gateway.metadata.MetadataRegistrationClient
import no.novari.flyt.kafka.instanceflow.headers.InstanceFlowHeaders
import no.novari.flyt.security.SourceApplication
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.endsWith
import org.hamcrest.Matchers.not
import org.hamcrest.Matchers.startsWith
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.MethodSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.any
import org.mockito.kotlin.argThat
import org.mockito.kotlin.doThrow
import org.mockito.kotlin.times
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.dao.DataAccessResourceFailureException
import org.springframework.http.MediaType
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.kafka.config.KafkaListenerEndpointRegistry
import org.springframework.mock.http.MockHttpInputMessage
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean
import org.springframework.test.json.JsonCompareMode
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.ResultActions
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.springframework.web.client.RestClientException
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
import tools.jackson.databind.json.JsonMapper
import tools.jackson.databind.node.ArrayNode
import tools.jackson.databind.node.ObjectNode
import java.net.InetSocketAddress
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Starts the app with its own configuration and a Postgres container, behind the context path the overlays set. Only
 * the token decoding is mocked, so flyt-security-starter's check of the ISY Graving client runs as in production.
 */
@SpringBootTest(
    properties = [
        "fint.org-id=fintlabs.no",
        "novari.kafka.topic.org-id=fintlabs-no",
        "spring.kafka.listener.auto-startup=false",
        "spring.kafka.admin.auto-create=false",
        "fint.flyt.authorization.sso.client-id=internal-client",
        "fint.flyt.authorization.sso.client-secret=test",
        "fint.sso.client-id=file-client",
        "fint.sso.client-secret=test",
        "fint.flyt.isygraving.sso.client-id=$ISY_GRAVING_CLIENT",
        "NOVARI_FLYT_ISY_GRAVING_DISPATCH_API_KEY=test",
        "server.servlet.context-path=$CONTEXT_PATH",
        "novari.flyt.gateway-starter.check-integration-exists=false",
    ],
)
@AutoConfigureMockMvc
@Testcontainers
class IsyGravingApplicationTest {
    @Autowired
    private lateinit var mvc: MockMvc

    @Autowired
    private lateinit var listeners: KafkaListenerEndpointRegistry

    @MockitoBean
    private lateinit var jwtDecoder: JwtDecoder

    @MockitoBean
    private lateinit var caseStatusService: CaseStatusService

    @MockitoBean
    private lateinit var fileClient: FileClient

    @MockitoBean
    private lateinit var instanceErrorEvents: InstanceErrorEventProducerService

    @MockitoBean
    private lateinit var receivedInstanceEvents: ReceivedInstanceEventProducerService

    @MockitoBean
    private lateinit var archiveCaseClient: ArchiveCaseClient

    @MockitoBean
    private lateinit var metadataRegistrationClient: MetadataRegistrationClient

    @MockitoSpyBean
    private lateinit var dispatchContextService: DispatchContextService

    @Autowired
    private lateinit var caseDispatchService: CaseDispatchService

    @ParameterizedTest
    @ValueSource(strings = ["case", "journalpost"])
    fun `the ISY Graving client can register metadata for either integration`(integrationId: String) {
        whenever(jwtDecoder.decode(any())).thenReturn(token(ISY_GRAVING_CLIENT))

        postMetadata(metadataBody(integrationId)).andExpect(status().isAccepted)

        verify(metadataRegistrationClient).register(
            argThat {
                sourceApplicationId == SourceApplication.ISY_GRAVING.id &&
                    sourceApplicationIntegrationId == integrationId &&
                    version == 2L &&
                    instanceMetadata.instanceValueMetadata.single().key == "caseId"
            },
        )
    }

    @Test
    fun `only the ISY Graving client can register metadata`() {
        val body = metadataBody("case")
        postMetadata(body, authenticated = false).andExpect(status().isUnauthorized)

        whenever(jwtDecoder.decode(any())).thenReturn(token("another-client"))
        postMetadata(body).andExpect(status().isUnauthorized)

        verifyNoInteractions(metadataRegistrationClient)
    }

    @ParameterizedTest
    @MethodSource("invalidMetadataRequests", "oversizedMetadataRequests")
    fun `invalid metadata is rejected before registration`(
        expectedMessage: String,
        body: String,
    ) {
        whenever(jwtDecoder.decode(any())).thenReturn(token(ISY_GRAVING_CLIENT))

        postMetadata(body)
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.message").value(containsString(expectedMessage)))
            .andExpect(jsonPath("$.message").value(not(containsString("no.novari.flyt"))))

        verifyNoInteractions(metadataRegistrationClient)
    }

    @Test
    fun `metadata accepts text at the database character limit`() {
        whenever(jwtDecoder.decode(any())).thenReturn(token(ISY_GRAVING_CLIENT))
        val text = "🚧".repeat(255)
        val category = categoryMetadata(text, valueMetadata(metadataField(text, text)))
        val body =
            metadataBody(
                integrationDisplayName = text,
                sourceApplicationIntegrationUri = "https://example.org/".padEnd(255, 'x'),
                instanceMetadata = collectionMetadata(metadataCollection(text, category, text)),
            )

        postMetadata(body).andExpect(status().isAccepted)

        verify(metadataRegistrationClient).register(any())
    }

    @Test
    fun `metadata can reuse a key in separate objects and contain fields only inside collections`() {
        whenever(jwtDecoder.decode(any())).thenReturn(token(ISY_GRAVING_CLIENT))
        val fields = valueMetadata(CASE_ID_FIELD)
        val instanceMetadata =
            collectionMetadata(
                metadataCollection("journalEntries", fields),
                metadataCollection("recipients", fields),
            )

        postMetadata(metadataBody("journalpost", instanceMetadata = instanceMetadata)).andExpect(status().isAccepted)

        verify(metadataRegistrationClient).register(any())
    }

    @ParameterizedTest
    @CsvSource("$ISY_GRAVING_CLIENT, 200", "internal-client, 401", "another-client, 401")
    fun `only the ISY Graving client reaches the ISY Graving routes`(
        client: String,
        expectedStatus: Int,
    ) {
        whenever(caseStatusService.getCaseStatus("instance-1")).thenReturn(CaseStatus("2026/1", "00123"))
        whenever(jwtDecoder.decode(any())).thenReturn(token(client))

        val result =
            mvc
                .perform(
                    get("$CONTEXT_PATH$API_BASE/instance-1/status")
                        .contextPath(CONTEXT_PATH)
                        .header("Authorization", "Bearer token"),
                ).andExpect(status().`is`(expectedStatus))

        if (expectedStatus == 200) {
            result.andExpect(
                content().json("""{"archiveCaseId":"2026/1","archiveCaseSystemId":"00123"}""", JsonCompareMode.STRICT),
            )
        }
    }

    @Test
    fun `a journal entry without a main document is rejected with 422`() {
        whenever(jwtDecoder.decode(any())).thenReturn(token(ISY_GRAVING_CLIENT))

        mvc
            .perform(
                post("$CONTEXT_PATH$API_BASE/journalpost")
                    .contextPath(CONTEXT_PATH)
                    .header("Authorization", "Bearer token")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(JOURNAL_POST_WITHOUT_MAIN_DOCUMENT),
            ).andExpect(status().isUnprocessableContent)

        verify(instanceErrorEvents).publishInstanceRejectedErrorEvent(any(), any<MissingMainDocumentException>())
    }

    @ParameterizedTest
    @ValueSource(ints = [2, 3])
    fun `a journal entry with multiple main documents is rejected with 422`(mainDocumentCount: Int) {
        whenever(jwtDecoder.decode(any())).thenReturn(token(ISY_GRAVING_CLIENT))
        val mapper =
            JsonMapper
                .shared()
        val payload = mapper.readTree(JOURNAL_POST_WITHOUT_MAIN_DOCUMENT)
        val documents = payload["journalEntries"][0]["documents"] as ArrayNode
        val mainDocument = documents[0].deepCopy() as ObjectNode
        mainDocument.put("mainDocument", true)
        repeat(mainDocumentCount) { documents.add(mainDocument.deepCopy()) }

        mvc
            .perform(
                post("$CONTEXT_PATH$API_BASE/journalpost")
                    .contextPath(CONTEXT_PATH)
                    .header("Authorization", "Bearer token")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(mapper.writeValueAsString(payload)),
            ).andExpect(status().isUnprocessableContent)

        verify(instanceErrorEvents).publishInstanceRejectedErrorEvent(any(), any<MultipleMainDocumentsException>())
        verifyNoInteractions(fileClient)
    }

    @Test
    fun `a document with an invalid media type is rejected with 422`() {
        postJournalPost(journalPost { it.put("mainDocument", true).put("mediaType", "pdf") })
            .andExpect(status().isUnprocessableContent)
            .andExpect(jsonPath("$.message").value("Invalid media type 'pdf'"))

        verify(instanceErrorEvents).publishInstanceRejectedErrorEvent(any(), any())
        verifyNoInteractions(fileClient)
    }

    @Test
    fun `a file id file-service sends that cannot be read gives 502, not 400`() {
        // What FileClient throws when file-service answers 200 with a body that is not a file id.
        whenever(fileClient.postFile(any<File>())).thenAnswer { invocation ->
            throw FileUploadException(
                file = invocation.getArgument(0),
                postResponse = "Error while extracting response for type [class java.util.UUID]",
                cause =
                    RestClientException(
                        "Error while extracting response for type [class java.util.UUID]",
                        HttpMessageNotReadableException("Not a UUID", MockHttpInputMessage(ByteArray(0))),
                    ),
            )
        }

        postJournalPost(journalPost { it.put("mainDocument", true) })
            .andExpect(status().isBadGateway)
            .andExpect(jsonPath("$.status").value(502))
            .andExpect(jsonPath("$.error").value("Bad Gateway"))
    }

    @Test
    fun `an invalid field is named in a 400 ErrorResponse`() {
        postJournalPost(journalPost { it.put("mainDocument", true).put("mediaType", "") })
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.status").value(400))
            .andExpect(jsonPath("$.error").value("Bad Request"))
            .andExpect(
                jsonPath("$.message").value(
                    "Invalid request. Missing required fields or invalid values: " +
                        "journalEntries[0].documents[0].mediaType: must not be blank",
                ),
            ).andExpect(jsonPath("$.path").value("$CONTEXT_PATH$API_BASE/journalpost"))

        verifyNoInteractions(fileClient)
    }

    @Test
    fun `invalid JSON gives a 400 ErrorResponse with a hint for an unquoted URL`() {
        postJournalPost("""{"callback": https://isy.example/receipt}""")
            .andExpect(status().isBadRequest)
            .andExpect(jsonPath("$.error").value("Bad Request"))
            .andExpect(jsonPath("$.message").value(startsWith("Invalid JSON: ")))
            .andExpect(jsonPath("$.message").value(endsWith("String values must be quoted, e.g. \"https://...\".")))
    }

    @ParameterizedTest
    @ValueSource(strings = ["case", "journalpost"])
    fun `an instance is not published when the callback cannot be stored`(type: String) {
        val failure = DataAccessResourceFailureException("Postgres is down")
        doThrow(failure).whenever(dispatchContextService).save(any<CaseInstance>())
        doThrow(failure).whenever(dispatchContextService).save(any<JournalPostInstance>())

        postInstance(type, "https://isy.example/receipt").andExpect(status().isInternalServerError)

        verifyNoInteractions(receivedInstanceEvents)
        verify(instanceErrorEvents).publishGeneralSystemErrorEvent(any())
    }

    @ParameterizedTest
    @ValueSource(strings = ["case", "journalpost"])
    fun `an instance that could not be published can be sent again and gets its receipt`(type: String) {
        withReceiptServer { callback, receipts ->
            doThrow(IllegalStateException("Kafka is down"))
                .doNothing()
                .whenever(receivedInstanceEvents)
                .publish(any(), any())

            postInstance(type, callback).andExpect(status().isInternalServerError)
            postInstance(type, callback).andExpect(status().isAccepted)
            instanceDispatched(type)

            assertThat(receipts).singleElement().asString().contains(""""archiveCaseId":"2026/123"""")
        }
    }

    @ParameterizedTest
    @ValueSource(strings = ["case", "journalpost"])
    fun `an accepted instance can be sent again before and after its receipt`(type: String) {
        withReceiptServer { callback, receipts ->
            postInstance(type, callback).andExpect(status().isAccepted)
            postInstance(type, callback).andExpect(status().isAccepted)
            instanceDispatched(type)
            assertThat(receipts).hasSize(1)

            postInstance(type, callback).andExpect(status().isAccepted)
            instanceDispatched(type)
            assertThat(receipts).hasSize(2)
        }
        verify(receivedInstanceEvents, times(3)).publish(any(), any())
    }

    @Test
    fun `a rejected journalpost does not replace the callback of an accepted one`() {
        withReceiptServer { callback, receipts ->
            postInstance("journalpost", callback).andExpect(status().isAccepted)
            postJournalPost(JOURNAL_POST_WITHOUT_MAIN_DOCUMENT).andExpect(status().isUnprocessableContent)
            instanceDispatched("journalpost")

            assertThat(receipts).hasSize(1)
        }
    }

    /** Stands in for the callback endpoint in ISY Graving and collects the receipts. */
    private fun withReceiptServer(test: (callback: String, receipts: List<String>) -> Unit) {
        val receipts = CopyOnWriteArrayList<String>()
        val server = HttpServer.create(InetSocketAddress("localhost", 0), 0)
        server.createContext("/receipt") { exchange ->
            receipts += exchange.requestBody.readAllBytes().decodeToString()
            exchange.sendResponseHeaders(204, -1)
            exchange.close()
        }
        server.start()
        try {
            test("http://localhost:${server.address.port}/receipt", receipts)
        } finally {
            server.stop(0)
        }
    }

    private fun postInstance(
        type: String,
        callback: String,
    ): ResultActions {
        whenever(fileClient.postFile(any<File>())).thenReturn(UUID.randomUUID())
        val mapper = JsonMapper.shared()
        val payload = mapper.readTree(journalPost { it.put("mainDocument", true) }) as ObjectNode
        payload.put("callback", callback)
        if (type == "case") payload.remove(listOf("archiveCaseId", "recipients", "journalEntries"))
        return send(type, mapper.writeValueAsString(payload))
    }

    private fun instanceDispatched(type: String) =
        caseDispatchService.handleInstanceDispatched(
            InstanceFlowHeaders(
                sourceApplicationId = 1L,
                correlationId = UUID.randomUUID(),
                sourceApplicationIntegrationId = type,
                sourceApplicationInstanceId = "GT_20260227_1715",
                archiveInstanceId = "2026/123",
            ),
        )

    private fun journalPost(changeFirstDocument: (ObjectNode) -> Unit): String {
        val mapper = JsonMapper.shared()
        val payload = mapper.readTree(JOURNAL_POST_WITHOUT_MAIN_DOCUMENT)
        changeFirstDocument(payload["journalEntries"][0]["documents"][0] as ObjectNode)
        return mapper.writeValueAsString(payload)
    }

    private fun postJournalPost(content: String): ResultActions = send("journalpost", content)

    private fun send(
        type: String,
        content: String,
    ): ResultActions {
        whenever(jwtDecoder.decode(any())).thenReturn(token(ISY_GRAVING_CLIENT))
        return mvc.perform(
            post("$CONTEXT_PATH$API_BASE/$type")
                .contextPath(CONTEXT_PATH)
                .header("Authorization", "Bearer token")
                .contentType(MediaType.APPLICATION_JSON)
                .content(content),
        )
    }

    @Test
    fun `the instance-dispatched listener keeps its topic and the application group id`() {
        val containers = listeners.listenerContainers
        assertThat(containers.map { it.groupId }).containsOnly("fint-flyt-isy-graving-gateway")
        assertThat(containers.flatMap { it.containerProperties.topics!!.toList() })
            .containsExactly("fintlabs-no.flyt.event.instance-dispatched")
    }

    /** Fails when a springdoc upgrade makes the UI load a file that is not in `novari.flyt.security.public-paths`. */
    @Test
    fun `docs openapi json matches the generated OpenAPI document`() {
        assertOpenApiFileIsUpToDate(getWithoutToken("$API_BASE/v3/api-docs").contentAsString)
    }

    @Test
    fun `Swagger UI and everything it loads are public`() {
        val redirect = getWithoutToken("$API_BASE/swagger-ui")
        assertThat(redirect.status).isEqualTo(302)
        assertThat(redirect.redirectedUrl).endsWith("$CONTEXT_PATH$API_BASE/swagger-ui/index.html")

        val index = getWithoutToken("$API_BASE/swagger-ui/index.html")
        assertThat(index.status).isEqualTo(200)
        val files =
            Regex("""(?:src|href)="(?:\./)?([^"/:]+)"""")
                .findAll(index.contentAsString)
                .map { it.groupValues[1] }
                .toList()
        assertThat(files).contains("swagger-ui-bundle.js", "swagger-initializer.js")
        files.forEach { file ->
            assertThat(getWithoutToken("$API_BASE/swagger-ui/$file").status).`as`(file).isEqualTo(200)
        }

        assertThat(getWithoutToken("$API_BASE/swagger-ui/swagger-initializer.js").contentAsString)
            .contains("$CONTEXT_PATH$API_BASE/v3/api-docs/swagger-config")
        assertThat(getWithoutToken("$API_BASE/v3/api-docs/swagger-config").status).isEqualTo(200)
        val apiDocs = getWithoutToken("$API_BASE/v3/api-docs")
        assertThat(apiDocs.status).isEqualTo(200)
        // Swagger UI only shows Authorize when the document has a security scheme.
        assertThat(apiDocs.contentAsString).contains("\"bearerAuth\"")
        assertThat(getWithoutToken("$API_BASE/v3/api-docs.yaml").status).isEqualTo(200)
        assertThat(getWithoutToken("$API_BASE/instance-1/status").status).isEqualTo(401)
    }

    // NAM sets aud to the client that asked for a client_credentials token.
    private fun token(client: String): Jwt =
        Jwt
            .withTokenValue("token")
            .header("alg", "none")
            .subject(client)
            .audience(listOf(client))
            .issuedAt(Instant.now())
            .expiresAt(Instant.now().plusSeconds(60))
            .build()

    private fun getWithoutToken(path: String): MockHttpServletResponse =
        mvc.perform(get(CONTEXT_PATH + path).contextPath(CONTEXT_PATH)).andReturn().response

    private fun postMetadata(
        body: String,
        authenticated: Boolean = true,
    ): ResultActions =
        mvc.perform(
            post("$CONTEXT_PATH/api/isygraving/metadata")
                .contextPath(CONTEXT_PATH)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body)
                .apply { if (authenticated) header("Authorization", "Bearer token") },
        )

    companion object {
        @JvmStatic
        fun invalidMetadataRequests(): List<Arguments> =
            listOf(
                Arguments.of("sourceApplicationIntegrationId: must be case or journalpost", metadataBody("unknown")),
                Arguments.of("version: must be greater than 0", metadataBody(version = "0")),
                Arguments.of("Invalid value at version", metadataBody(version = "3.7")),
                Arguments.of("Invalid value at version", metadataBody(version = "3.0")),
                Arguments.of("Invalid value at version", metadataBody(version = "\"3\"")),
                Arguments.of(
                    "instanceMetadata: must contain at least one field",
                    metadataBody(instanceMetadata = "{}"),
                ),
                Arguments.of(
                    "Unknown field: instanceMetadata.instanceValueMetdata",
                    metadataBody(instanceMetadata = """{"instanceValueMetdata": []}"""),
                ),
                Arguments.of(
                    "Unknown field: unexpected",
                    metadataBody().replace("\"version\": 2,", "\"version\": 2, \"unexpected\": true,"),
                ),
                Arguments.of(
                    "Unknown field: instanceMetadata.instanceValueMetadata[0].unexpected",
                    metadataBody(
                        instanceMetadata =
                            valueMetadata(
                                """{"key":"caseId","displayName":"Case ID","type":"STRING","unexpected":0}""",
                            ),
                    ),
                ),
                Arguments.of(
                    "instanceMetadata.instanceValueMetadata[0].displayName: missing or null value",
                    metadataBody(instanceMetadata = valueMetadata("""{"key":"caseId","type":"STRING"}""")),
                ),
                Arguments.of(
                    "Duplicate Object property \"version\"",
                    metadataBody().replace("\"version\": 2,", "\"version\": 2, \"version\": 3,"),
                ),
                Arguments.of(
                    "instanceMetadata.instanceValueMetadata[1].key: duplicate key 'caseId'",
                    metadataBody(instanceMetadata = valueMetadata(CASE_ID_FIELD, CASE_ID_FIELD)),
                ),
                Arguments.of(
                    "objectMetadata.instanceValueMetadata[1].key: duplicate key 'caseId'",
                    metadataBody(
                        instanceMetadata =
                            collectionMetadata(
                                metadataCollection("recipients", valueMetadata(CASE_ID_FIELD, CASE_ID_FIELD)),
                            ),
                    ),
                ),
                Arguments.of(
                    "instanceObjectCollectionMetadata[1].key: duplicate key 'recipients'",
                    metadataBody(
                        instanceMetadata =
                            collectionMetadata(
                                metadataCollection("recipients", valueMetadata(CASE_ID_FIELD)),
                                metadataCollection("recipients", valueMetadata(CASE_ID_FIELD)),
                            ),
                    ),
                ),
                Arguments.of(
                    "instanceValueMetadata[0].key: must not be blank",
                    metadataBody(instanceMetadata = valueMetadata(CASE_ID_FIELD.replace("caseId", " "))),
                ),
                Arguments.of(
                    "instanceValueMetadata[0].displayName: must not be blank",
                    metadataBody(instanceMetadata = valueMetadata(CASE_ID_FIELD.replace("Case ID", " "))),
                ),
                Arguments.of(
                    "instanceObjectCollectionMetadata[0].key: must not be blank",
                    metadataBody(
                        instanceMetadata = collectionMetadata(metadataCollection(" ", valueMetadata(CASE_ID_FIELD))),
                    ),
                ),
                Arguments.of(
                    "instanceObjectCollectionMetadata[0].displayName: must not be blank",
                    metadataBody(
                        instanceMetadata =
                            collectionMetadata(metadataCollection("recipients", valueMetadata(CASE_ID_FIELD), " ")),
                    ),
                ),
                Arguments.of(
                    "categories[0].displayName: must not be blank",
                    metadataBody(
                        instanceMetadata = """{"categories":[{"displayName":" ","content":${valueMetadata(
                            CASE_ID_FIELD,
                        )}}]}""",
                    ),
                ),
                Arguments.of(
                    "categories[0].content.instanceValueMetadata[0].key: duplicate key 'caseId'",
                    metadataBody(
                        instanceMetadata =
                            """
                            {
                              "instanceValueMetadata": [$CASE_ID_FIELD],
                              "categories": [{"displayName":"Case","content":${valueMetadata(CASE_ID_FIELD)}}]
                            }
                            """.trimIndent(),
                    ),
                ),
            )

        @JvmStatic
        fun oversizedMetadataRequests(): List<Arguments> {
            val longText = "a".repeat(256)
            val fields = valueMetadata(CASE_ID_FIELD)
            return listOf(
                Arguments.of(
                    "integrationDisplayName: must be at most 255 characters",
                    metadataBody(integrationDisplayName = longText),
                ),
                Arguments.of(
                    "sourceApplicationIntegrationUri: must be at most 255 characters",
                    metadataBody(sourceApplicationIntegrationUri = "https://example.org/".padEnd(256, 'x')),
                ),
                Arguments.of(
                    "instanceMetadata.instanceValueMetadata[0].key: must be at most 255 characters",
                    metadataBody(instanceMetadata = valueMetadata(metadataField(longText, "Case ID"))),
                ),
                Arguments.of(
                    "objectMetadata.instanceValueMetadata[0].displayName: must be at most 255 characters",
                    metadataBody(
                        instanceMetadata =
                            collectionMetadata(
                                metadataCollection("recipients", valueMetadata(metadataField("caseId", longText))),
                            ),
                    ),
                ),
                Arguments.of(
                    "instanceMetadata.instanceObjectCollectionMetadata[0].key: must be at most 255 characters",
                    metadataBody(
                        instanceMetadata = collectionMetadata(metadataCollection(longText, fields, "Recipients")),
                    ),
                ),
                Arguments.of(
                    "instanceMetadata.instanceObjectCollectionMetadata[0].displayName: must be at most 255 characters",
                    metadataBody(
                        instanceMetadata = collectionMetadata(metadataCollection("recipients", fields, longText)),
                    ),
                ),
                Arguments.of(
                    "instanceMetadata.categories[0].displayName: must be at most 255 characters",
                    metadataBody(instanceMetadata = categoryMetadata(longText, fields)),
                ),
            )
        }

        @Container
        @JvmStatic
        val postgres: PostgreSQLContainer = PostgreSQLContainer("postgres:16-alpine")

        @JvmStatic
        @DynamicPropertySource
        fun properties(registry: DynamicPropertyRegistry) {
            registry.add("fint.database.url", postgres::getJdbcUrl)
            registry.add("fint.database.username", postgres::getUsername)
            registry.add("fint.database.password", postgres::getPassword)
            registry.add("spring.datasource.hikari.schema") { "public" }
            registry.add("spring.flyway.schemas") { "public" }
            registry.add("spring.flyway.default-schema") { "public" }
        }
    }
}

private fun metadataBody(
    integrationId: String = "case",
    version: String = "2",
    instanceMetadata: String = valueMetadata(CASE_ID_FIELD),
    integrationDisplayName: String = "ISY Graving",
    sourceApplicationIntegrationUri: String? = null,
): String =
    """
    {
      "sourceApplicationId": "999",
      "sourceApplicationIntegrationId": "$integrationId",
      "integrationDisplayName": "$integrationDisplayName",
      "sourceApplicationIntegrationUri": ${sourceApplicationIntegrationUri?.let { "\"$it\"" } ?: "null"},
      "version": $version,
      "instanceMetadata": $instanceMetadata
    }
    """.trimIndent()

private fun valueMetadata(vararg fields: String): String = """{"instanceValueMetadata":[${fields.joinToString()}]}"""

private fun metadataField(
    key: String,
    displayName: String,
): String = """{"key":"$key","displayName":"$displayName","type":"STRING"}"""

private fun collectionMetadata(vararg collections: String): String =
    """{"instanceObjectCollectionMetadata":[${collections.joinToString()}]}"""

private fun metadataCollection(
    key: String,
    content: String,
    displayName: String = key,
): String = """{"key":"$key","displayName":"$displayName","objectMetadata":$content}"""

private fun categoryMetadata(
    displayName: String,
    content: String,
): String = """{"categories":[{"displayName":"$displayName","content":$content}]}"""

private const val CASE_ID_FIELD = """{"key":"caseId","displayName":"Case ID","type":"STRING"}"""

private const val ISY_GRAVING_CLIENT = "isygraving-client"
private const val CONTEXT_PATH = "/beta/afk-no"
private const val API_BASE = "/api/isygraving/instances"
private const val JOURNAL_POST_WITHOUT_MAIN_DOCUMENT = """
{
  "tenant": "more_romsdal", "id": "1715", "caseId": "GT_20260227_1715", "caseType": "Gravetillatelse",
  "businessArea": "Gravetillatelse", "businessAreaType": "Graving i veibanen",
  "caseArchiveGuid": "d1aa088b-f3a7-438f-bf4f-be6cc74ac5d6", "municipalityName": "Birkenes",
  "locationReference": "FV3750", "locationReferenceFull": "FV3750 S1D1 m4435", "locationReferenceFormatted": "Fv.3750",
  "streetName": "Urdalsveien", "caseDate": "2026-03-13", "caseYear": "2026", "caseResponsible": "admin@isycase.isy.se",
  "status": "status.beviljat", "statusName": "Innvilget", "archiveCaseId": "2026/123",
  "callback": "https://localhost:5001/Case/Public/SetArchiveJournalPostReference",
  "recipients": [
    { "name": "AmiciviASta", "address": "Slielunden 31 F", "postalCode": "1523", "city": "Moss", "organizationNumber": "998736080" }
  ],
  "journalEntries": [
    {
      "documentType": "I",
      "documents": [
        {
          "title": "Ok-bilde", "fileName": "Ok-bilde.png", "mainDocument": false, "lastModified": "2026-03-13",
          "status": "status.beviljat", "mediaType": "image/png", "documentBase64": "ZmlsZTI="
        }
      ]
    }
  ]
}
"""
