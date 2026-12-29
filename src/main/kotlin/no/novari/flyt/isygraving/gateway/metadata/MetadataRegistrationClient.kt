package no.novari.flyt.isygraving.gateway.metadata

import no.novari.flyt.gateway.metadata.model.IntegrationMetadata
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.client.ClientHttpResponse
import org.springframework.security.oauth2.core.OAuth2AuthorizationException
import org.springframework.stereotype.Component
import org.springframework.web.client.RestClient
import org.springframework.web.client.RestClientException
import org.springframework.web.server.ResponseStatusException
import java.io.IOException

@Component
class MetadataRegistrationClient(
    @param:Qualifier("intgrConfRestClient")
    private val restClient: RestClient,
) {
    fun register(metadata: IntegrationMetadata) {
        val status =
            try {
                restClient
                    .post()
                    .uri("/metadata")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(metadata)
                    .exchange { _, response ->
                        response.statusCode.also {
                            if (it == HttpStatus.BAD_REQUEST) {
                                logRejectedMetadata(metadata, response)
                            }
                        }
                    }
            } catch (exception: RestClientException) {
                throw registrationFailed("Could not reach the metadata API", exception)
            } catch (exception: OAuth2AuthorizationException) {
                throw registrationFailed("Could not authorize the gateway with the metadata API", exception)
            }

        when (status) {
            HttpStatus.CREATED -> {
                return
            }

            HttpStatus.BAD_REQUEST -> {
                throw ResponseStatusException(HttpStatus.BAD_REQUEST, "Flyt rejected the metadata.")
            }

            HttpStatus.CONFLICT -> {
                throw ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Metadata version ${metadata.version} already exists for ${metadata.sourceApplicationIntegrationId}.",
                )
            }

            else -> {
                throw registrationFailed("The metadata API returned $status")
            }
        }
    }

    private fun logRejectedMetadata(
        metadata: IntegrationMetadata,
        response: ClientHttpResponse,
    ) {
        val detail =
            try {
                response.body
                    .readNBytes(MAX_REJECTION_DETAIL_BYTES)
                    .toString(Charsets.UTF_8)
                    .replace('\n', ' ')
                    .replace('\r', ' ')
                    .ifBlank { "empty response" }
            } catch (_: IOException) {
                "response body unavailable"
            }
        log.warn(
            "Flyt rejected metadata for {} version {}: {}",
            metadata.sourceApplicationIntegrationId,
            metadata.version,
            detail,
        )
    }

    private fun registrationFailed(
        message: String,
        cause: Throwable? = null,
    ): ResponseStatusException {
        log.warn(message, cause)
        return ResponseStatusException(HttpStatus.BAD_GATEWAY, "Flyt could not register the metadata.", cause)
    }

    private companion object {
        const val MAX_REJECTION_DETAIL_BYTES = 512
        val log = LoggerFactory.getLogger(MetadataRegistrationClient::class.java)
    }
}
