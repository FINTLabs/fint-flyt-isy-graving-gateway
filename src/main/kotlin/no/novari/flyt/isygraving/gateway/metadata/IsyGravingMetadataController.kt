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
import org.springframework.web.bind.WebDataBinder
import org.springframework.web.bind.annotation.InitBinder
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

    @InitBinder
    fun initBinder(binder: WebDataBinder) {
        binder.addValidators(IsyGravingMetadataValidator)
    }

    @Operation(
        summary = "Register integration metadata",
        description =
            "Submits a complete metadata version for a case or journal post in the current organization. " +
                "Keys, display names and the integration URI can be up to $MAX_METADATA_TEXT_LENGTH characters.",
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
                description = "Invalid metadata. The response describes the invalid fields.",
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
                description =
                    "Flyt could not confirm registration of the metadata. The version may have been stored if " +
                        "the call timed out. Resubmitting the same version can return 409 Conflict.",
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

private const val CASE_METADATA_FIELDS = """
      { "key": "tenant", "displayName": "Tenant", "type": "STRING" },
      { "key": "id", "displayName": "ID", "type": "STRING" },
      { "key": "caseId", "displayName": "Case ID", "type": "STRING" },
      { "key": "caseType", "displayName": "Case type", "type": "STRING" },
      { "key": "businessArea", "displayName": "Business area", "type": "STRING" },
      { "key": "businessAreaType", "displayName": "Business area type", "type": "STRING" },
      { "key": "caseArchiveGuid", "displayName": "Archive GUID", "type": "STRING" },
      { "key": "municipalityName", "displayName": "Municipality", "type": "STRING" },
      { "key": "locationReference", "displayName": "Location reference", "type": "STRING" },
      { "key": "locationReferenceFull", "displayName": "Full location reference", "type": "STRING" },
      { "key": "locationReferenceFormatted", "displayName": "Formatted location reference", "type": "STRING" },
      { "key": "streetName", "displayName": "Street name", "type": "STRING" },
      { "key": "caseDate", "displayName": "Case date", "type": "STRING" },
      { "key": "caseYear", "displayName": "Case year", "type": "STRING" },
      { "key": "caseResponsible", "displayName": "Case worker", "type": "STRING" },
      { "key": "status", "displayName": "Status", "type": "STRING" },
      { "key": "statusName", "displayName": "Status name", "type": "STRING" }"""

private const val CASE_METADATA = """
{
  "sourceApplicationIntegrationId": "case",
  "integrationDisplayName": "ISY Graving case",
  "version": 1,
  "instanceMetadata": {
    "instanceValueMetadata": [$CASE_METADATA_FIELDS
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
    "instanceValueMetadata": [$CASE_METADATA_FIELDS,
      { "key": "archiveCaseId", "displayName": "Archive case ID", "type": "STRING" }
    ],
    "instanceObjectCollectionMetadata": [
      {
        "key": "recipients",
        "displayName": "Recipients",
        "objectMetadata": {
          "instanceValueMetadata": [
            { "key": "name", "displayName": "Name", "type": "STRING" },
            { "key": "address", "displayName": "Address", "type": "STRING" },
            { "key": "postalCode", "displayName": "Postal code", "type": "STRING" },
            { "key": "city", "displayName": "City", "type": "STRING" },
            { "key": "organizationNumber", "displayName": "Organization number", "type": "STRING" }
          ]
        }
      },
      {
        "key": "journalEntries",
        "displayName": "Journal entries",
        "objectMetadata": {
          "instanceValueMetadata": [
            { "key": "documentType", "displayName": "Document type", "type": "STRING" },
            { "key": "documentTypeDescription", "displayName": "Document type description", "type": "STRING" },
            { "key": "description", "displayName": "Description", "type": "STRING" },
            { "key": "mainDocumentTitle", "displayName": "Main document title", "type": "STRING" },
            { "key": "mainDocumentFileName", "displayName": "Main document file name", "type": "STRING" },
            { "key": "mainDocumentTags", "displayName": "Main document tags", "type": "STRING" },
            { "key": "mainDocumentLastModified", "displayName": "Main document last modified", "type": "STRING" },
            { "key": "mainDocumentStatus", "displayName": "Main document status", "type": "STRING" },
            { "key": "mainDocumentMediaType", "displayName": "Main document media type", "type": "STRING" },
            { "key": "mainDocumentBase64", "displayName": "Main document", "type": "FILE" }
          ],
          "instanceObjectCollectionMetadata": [
            {
              "key": "attachments",
              "displayName": "Attachments",
              "objectMetadata": {
                "instanceValueMetadata": [
                  { "key": "title", "displayName": "Title", "type": "STRING" },
                  { "key": "fileName", "displayName": "File name", "type": "STRING" },
                  { "key": "tags", "displayName": "Tags", "type": "STRING" },
                  { "key": "lastModified", "displayName": "Last modified", "type": "STRING" },
                  { "key": "status", "displayName": "Status", "type": "STRING" },
                  { "key": "mediaType", "displayName": "Media type", "type": "STRING" },
                  { "key": "documentBase64", "displayName": "File", "type": "FILE" }
                ]
              }
            }
          ]
        }
      }
    ]
  }
}
"""
