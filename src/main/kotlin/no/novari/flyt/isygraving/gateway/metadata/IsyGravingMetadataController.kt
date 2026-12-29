package no.novari.flyt.isygraving.gateway.metadata

import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.ExampleObject
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import no.novari.flyt.gateway.instance.error.ErrorResponse
import no.novari.flyt.gateway.metadata.model.IntegrationMetadata
import no.novari.flyt.security.FlytSecurityProperties
import no.novari.flyt.security.UrlPaths.EXTERNAL_API
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import io.swagger.v3.oas.annotations.parameters.RequestBody as OpenApiRequestBody

@Tag(name = "Metadata", description = "Register versioned field definitions for ISY Graving integrations.")
@RestController
@RequestMapping("$EXTERNAL_API/isygraving/metadata")
class IsyGravingMetadataController(
    private val metadataClient: MetadataRegistrationClient,
    securityProperties: FlytSecurityProperties,
) {
    private val sourceApplicationId = requireNotNull(securityProperties.external.sourceApplication).id

    @Operation(
        summary = "Register integration metadata",
        description = "Submits a complete metadata version for a case or journal post in the current organization.",
        requestBody =
            OpenApiRequestBody(
                required = true,
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = IsyGravingMetadataRequest::class),
                        examples = [
                            ExampleObject(name = "case", value = CASE_METADATA),
                            ExampleObject(name = "journalpost", value = JOURNAL_POST_METADATA),
                        ],
                    ),
                ],
            ),
        responses = [
            ApiResponse(
                responseCode = "202",
                description = "Flyt has stored the metadata version.",
                content = [Content()],
            ),
            ApiResponse(
                responseCode = "400",
                description = "Invalid metadata.",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = ErrorResponse::class),
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "401",
                description = "Missing or invalid bearer token, or a token from another client.",
                content = [Content()],
            ),
            ApiResponse(
                responseCode = "409",
                description = "The metadata version already exists.",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = ErrorResponse::class),
                    ),
                ],
            ),
            ApiResponse(
                responseCode = "502",
                description = "Flyt could not confirm registration of the metadata.",
                content = [
                    Content(
                        mediaType = MediaType.APPLICATION_JSON_VALUE,
                        schema = Schema(implementation = ErrorResponse::class),
                    ),
                ],
            ),
        ],
    )
    @PostMapping(consumes = [MediaType.APPLICATION_JSON_VALUE])
    fun registerMetadata(
        @Valid @RequestBody metadata: IsyGravingMetadataRequest,
    ): ResponseEntity<Void> {
        metadataClient.register(
            IntegrationMetadata(
                sourceApplicationId = sourceApplicationId,
                sourceApplicationIntegrationId = metadata.sourceApplicationIntegrationId,
                sourceApplicationIntegrationUri = metadata.sourceApplicationIntegrationUri,
                integrationDisplayName = metadata.integrationDisplayName,
                version = metadata.version,
                instanceMetadata = metadata.instanceMetadata,
            ),
        )
        return ResponseEntity.accepted().build()
    }
}

private const val CASE_METADATA = """
{
  "sourceApplicationIntegrationId": "case",
  "integrationDisplayName": "ISY Graving case",
  "version": 1,
  "instanceMetadata": {
    "instanceValueMetadata": [
      { "key": "caseId", "displayName": "Case ID", "type": "STRING" }
    ]
  }
}
"""

private const val JOURNAL_POST_METADATA = """
{
  "sourceApplicationIntegrationId": "journalpost",
  "integrationDisplayName": "ISY Graving journal post",
  "version": 1,
  "instanceMetadata": {
    "instanceValueMetadata": [
      { "key": "archiveCaseId", "displayName": "Archive case ID", "type": "STRING" },
      { "key": "mainDocumentBase64", "displayName": "Main document", "type": "FILE" }
    ]
  }
}
"""
