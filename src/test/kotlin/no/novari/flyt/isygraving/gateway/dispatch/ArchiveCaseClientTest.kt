package no.novari.flyt.isygraving.gateway.dispatch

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

    @ParameterizedTest
    @ValueSource(strings = ["1100135266", "02147483648", "sak-123"])
    fun `reads the case system id as text using the full archive instance id`(systemId: String) {
        server
            .expect(requestTo("$LOOKUP_URL?archiveInstanceId=2024%2F123-%5B1%2C2%5D"))
            .andRespond(withSuccess("""{"systemId":{"identifikatorverdi":"$systemId"}}""", MediaType.APPLICATION_JSON))

        assertEquals(systemId, client.getArchiveCaseSystemId("2024/123-[1,2]"))
        server.verify()
    }

    @ParameterizedTest
    @ValueSource(
        strings = [
            "{}",
            """{"systemId":null}""",
            """{"systemId":{"identifikatorverdi":" "}}""",
            """{"systemId":{"identifikatorverdi":"-1"}}""",
        ],
    )
    fun `returns no identifier for a missing blank or negative system id`(body: String) {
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
