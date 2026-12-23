package no.novari.flyt.isygraving

import no.novari.flyt.gateway.instance.FileClient
import no.novari.flyt.gateway.instance.exception.FileUploadException
import no.novari.flyt.gateway.instance.kafka.InstanceErrorEventProducerService
import no.novari.flyt.gateway.instance.model.File
import no.novari.flyt.isygraving.gateway.instance.CaseStatusService
import no.novari.flyt.isygraving.gateway.instance.mapping.MissingMainDocumentException
import no.novari.flyt.isygraving.gateway.instance.mapping.MultipleMainDocumentsException
import no.novari.flyt.isygraving.gateway.instance.model.CaseStatus
import org.assertj.core.api.Assertions.assertThat
import org.hamcrest.Matchers.endsWith
import org.hamcrest.Matchers.startsWith
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.junit.jupiter.params.provider.ValueSource
import org.mockito.kotlin.any
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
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
import java.time.Instant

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

    private fun journalPost(changeFirstDocument: (ObjectNode) -> Unit): String {
        val mapper = JsonMapper.shared()
        val payload = mapper.readTree(JOURNAL_POST_WITHOUT_MAIN_DOCUMENT)
        changeFirstDocument(payload["journalEntries"][0]["documents"][0] as ObjectNode)
        return mapper.writeValueAsString(payload)
    }

    private fun postJournalPost(content: String): ResultActions {
        whenever(jwtDecoder.decode(any())).thenReturn(token(ISY_GRAVING_CLIENT))
        return mvc.perform(
            post("$CONTEXT_PATH$API_BASE/journalpost")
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

    companion object {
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
