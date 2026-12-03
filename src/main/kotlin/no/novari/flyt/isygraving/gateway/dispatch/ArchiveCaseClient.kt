package no.novari.flyt.isygraving.gateway.dispatch

import com.fasterxml.jackson.databind.JsonNode
import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.web.client.HttpClientErrorException
import org.springframework.web.client.RestClient
import org.springframework.web.client.body

class ArchiveCaseClient(
    private val restClient: RestClient,
) {
    fun getArchiveCaseSystemId(archiveInstanceId: String): String? =
        try {
            restClient
                .get()
                .uri("/api/intern-klient/arkiv/saker?archiveInstanceId={archiveInstanceId}", archiveInstanceId)
                .retrieve()
                .body<JsonNode>()
                ?.path("systemId")
                ?.path("identifikatorverdi")
                ?.takeIf { it.isTextual || it.isIntegralNumber }
                ?.asText()
                ?.takeUnless { it.isBlank() || NEGATIVE_INTEGER.matches(it.trim()) }
        } catch (_: HttpClientErrorException.NotFound) {
            null
        } catch (_: HttpClientErrorException.BadRequest) {
            null
        } catch (ex: RuntimeException) {
            log.atWarn {
                message = "Archive case lookup failed, sending callback with null archiveCaseSystemId"
                payload = mapOf("archiveInstanceId" to archiveInstanceId)
                cause = ex
            }
            null
        }

    companion object {
        private val NEGATIVE_INTEGER = Regex("-[0-9]+")
        private val log = KotlinLogging.logger {}
    }
}
