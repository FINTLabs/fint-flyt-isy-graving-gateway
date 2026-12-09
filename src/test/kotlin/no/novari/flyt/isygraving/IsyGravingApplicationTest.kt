package no.novari.flyt.isygraving

import no.novari.flyt.isygraving.gateway.instance.CaseStatusService
import no.novari.flyt.isygraving.gateway.instance.model.CaseStatus
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.mockito.kotlin.any
import org.mockito.kotlin.whenever
import org.springframework.beans.factory.annotation.Autowired
import org.springframework.boot.test.context.SpringBootTest
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc
import org.springframework.kafka.config.KafkaListenerEndpointRegistry
import org.springframework.mock.web.MockHttpServletResponse
import org.springframework.security.oauth2.jwt.Jwt
import org.springframework.security.oauth2.jwt.JwtDecoder
import org.springframework.test.context.DynamicPropertyRegistry
import org.springframework.test.context.DynamicPropertySource
import org.springframework.test.context.bean.override.mockito.MockitoBean
import org.springframework.test.json.JsonCompareMode
import org.springframework.test.web.servlet.MockMvc
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.content
import org.springframework.test.web.servlet.result.MockMvcResultMatchers.status
import org.testcontainers.junit.jupiter.Container
import org.testcontainers.junit.jupiter.Testcontainers
import org.testcontainers.postgresql.PostgreSQLContainer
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

    @ParameterizedTest
    @CsvSource("$ISY_GRAVING_CLIENT, 200", "internal-client, 401", "another-client, 401")
    fun `only the ISY Graving client reaches the ISY Graving routes`(
        client: String,
        expectedStatus: Int,
    ) {
        whenever(caseStatusService.getCaseStatus("instance-1")).thenReturn(CaseStatus("2026/1", "00123"))
        // NAM sets aud to the client that asked for a client_credentials token.
        whenever(jwtDecoder.decode(any())).thenReturn(
            Jwt
                .withTokenValue("token")
                .header("alg", "none")
                .subject(client)
                .audience(listOf(client))
                .issuedAt(Instant.now())
                .expiresAt(Instant.now().plusSeconds(60))
                .build(),
        )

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
    fun `the instance-dispatched listener keeps its topic and the application group id`() {
        val containers = listeners.listenerContainers
        assertThat(containers.map { it.groupId }).containsOnly("fint-flyt-isy-graving-gateway")
        assertThat(containers.flatMap { it.containerProperties.topics!!.toList() })
            .containsExactly("fintlabs-no.flyt.event.instance-dispatched")
    }

    /** Fails when a springdoc upgrade makes the UI load a file that is not in `novari.flyt.security.public-paths`. */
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
