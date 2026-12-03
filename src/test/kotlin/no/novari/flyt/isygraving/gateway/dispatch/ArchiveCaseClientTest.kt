package no.novari.flyt.isygraving.gateway.dispatch

import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import org.junit.jupiter.params.provider.ValueSource
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.test.web.client.MockRestServiceServer
import org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo
import org.springframework.test.web.client.response.MockRestResponseCreators.withStatus
import org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess
import org.springframework.web.client.RestClient
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ArchiveCaseClientTest {
    private val builder = RestClient.builder().baseUrl("http://archive-gateway/mrfylke-no")
    private val server = MockRestServiceServer.bindTo(builder).build()
    private val client = ArchiveCaseClient(builder.build())

    @Test
    fun `reads the case system id using the full archive instance id`() {
        server
            .expect(requestTo("$LOOKUP_URL?archiveInstanceId=2024%2F123-%5B1%2C2%5D"))
            .andRespond(withSuccess("""{"systemId":{"identifikatorverdi":"1100135266"}}""", MediaType.APPLICATION_JSON))

        assertEquals(1100135266, client.getArchiveCaseSystemId("2024/123-[1,2]"))
        server.verify()
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "{}",
            """{"systemId":null}""",
            """{"systemId":{"identifikatorverdi":"2147483648"}}""",
            """{"systemId":{"identifikatorverdi":"-1"}}""",
        ],
    )
    fun `returns no identifier when the case has no non-negative int32 system id`(body: String) {
        server
            .expect(requestTo("$LOOKUP_URL?archiveInstanceId=2024%2F123"))
            .andRespond(withSuccess(body, MediaType.APPLICATION_JSON))

        assertNull(client.getArchiveCaseSystemId("2024/123"))
        server.verify()
    }

    @ParameterizedTest
    @EnumSource(value = HttpStatus::class, names = ["BAD_REQUEST", "NOT_FOUND"])
    fun `returns no identifier when the archive case cannot be found`(status: HttpStatus) {
        server
            .expect(requestTo("$LOOKUP_URL?archiveInstanceId=2024%2F123"))
            .andRespond(withStatus(status))

        assertNull(client.getArchiveCaseSystemId("2024/123"))
        server.verify()
    }

    companion object {
        private const val LOOKUP_URL = "http://archive-gateway/mrfylke-no/api/intern-klient/arkiv/saker"
    }
}
