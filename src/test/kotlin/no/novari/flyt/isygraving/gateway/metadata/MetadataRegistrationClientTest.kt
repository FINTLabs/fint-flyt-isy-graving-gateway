package no.novari.flyt.isygraving.gateway.metadata

import no.novari.flyt.gateway.metadata.model.InstanceMetadataContent
import no.novari.flyt.gateway.metadata.model.InstanceValueMetadata
import no.novari.flyt.gateway.metadata.model.IntegrationMetadata
import no.novari.flyt.security.SourceApplication
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import org.springframework.http.HttpMethod
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.json.JsonCompareMode
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.content
import org.springframework.test.web.client.match.MockRestRequestMatchers.method
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withException
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.web.client.RestClient
import org.springframework.web.server.ResponseStatusException
import java.net.SocketTimeoutException
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class MetadataRegistrationClientTest {
    private val builder = RestClient.builder().baseUrl("http://intgr-conf-service/beta/afk-no/api/intern-klient")
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val client = MetadataRegistrationClient(builder.build())
    private val metadata =
        IntegrationMetadata(
            sourceApplicationId = SourceApplication.ISY_GRAVING.id,
            sourceApplicationIntegrationId = "case",
            sourceApplicationIntegrationUri = null,
            integrationDisplayName = "ISY Graving case",
            version = 2,
            instanceMetadata =
                InstanceMetadataContent(
                    instanceValueMetadata =
                        listOf(
                            InstanceValueMetadata("Case ID", InstanceValueMetadata.Type.STRING, "caseId"),
                        ),
                ),
        )

    @Test
    fun `posts the complete metadata to the organization scoped registration route`() {
        server
            .expect(requestTo(METADATA_URL))
            .andExpect(method(HttpMethod.POST))
            .andExpect(content().contentType(MediaType.APPLICATION_JSON))
            .andExpect(
                content().json(
                    """
                    {
                      "sourceApplicationId": ${SourceApplication.ISY_GRAVING.id},
                      "sourceApplicationIntegrationId": "case",
                      "integrationDisplayName": "ISY Graving case",
                      "version": 2,
                      "instanceMetadata": {
                        "instanceValueMetadata": [
                          {"key":"caseId","displayName":"Case ID","type":"STRING"}
                        ]
                      }
                    }
                    """.trimIndent(),
                    JsonCompareMode.LENIENT,
                ),
            ).andRespond(withStatus(HttpStatus.CREATED))

        client.register(metadata)
        server.verify()
    }

    @ParameterizedTest
    @CsvSource("400, 400", "409, 409", "403, 502", "500, 502", "202, 502")
    fun `returns an error unless Flyt confirms storage`(
        upstreamStatus: Int,
        expectedStatus: Int,
    ) {
        server.expect(requestTo(METADATA_URL)).andRespond(withStatus(HttpStatus.valueOf(upstreamStatus)))

        val exception = assertFailsWith<ResponseStatusException> { client.register(metadata) }

        assertEquals(expectedStatus, exception.statusCode.value())
        if (upstreamStatus == 409) {
            assertEquals("Metadata version 2 already exists for case.", exception.reason)
        }
        server.verify()
    }

    @Test
    fun `returns bad gateway when metadata registration times out`() {
        server.expect(requestTo(METADATA_URL)).andRespond(withException(SocketTimeoutException("Timed out")))

        val exception = assertFailsWith<ResponseStatusException> { client.register(metadata) }

        assertEquals(HttpStatus.BAD_GATEWAY, exception.statusCode)
        server.verify()
    }
}

private const val METADATA_URL = "http://intgr-conf-service/beta/afk-no/api/intern-klient/metadata"
