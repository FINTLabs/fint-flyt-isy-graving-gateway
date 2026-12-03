package no.novari.flyt.isygraving.gateway.dispatch

import com.fasterxml.jackson.databind.JsonNode
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import org.springframework.web.client.body

class ArchiveCaseClient(
    private val restClient: RestClient,
) {
    fun getIdentifierValue(archiveInstanceId: String): Int? =
        try {
            restClient
                .get()
                .uri("/api/intern-klient/arkiv/saker?archiveInstanceId={archiveInstanceId}", archiveInstanceId)
                .retrieve()
                .body<JsonNode>()
                ?.path("systemId")
                ?.path("identifikatorverdi")
                ?.asText()
                ?.toIntOrNull()
        } catch (_: HttpClientErrorException.NotFound) {
            null
        } catch (_: HttpClientErrorException.BadRequest) {
            null
        }
}
