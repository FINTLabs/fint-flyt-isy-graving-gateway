package no.novari.flyt.isygraving.gateway.instance

import io.github.oshai.kotlinlogging.KotlinLogging
import io.swagger.v3.oas.annotations.Operation
import io.swagger.v3.oas.annotations.Parameter
import io.swagger.v3.oas.annotations.callbacks.Callback
import io.swagger.v3.oas.annotations.media.Content
import io.swagger.v3.oas.annotations.media.Schema
import io.swagger.v3.oas.annotations.responses.ApiResponse
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.tags.Tag
import jakarta.validation.Valid
import no.novari.flyt.gateway.instance.InstanceProcessor
import no.novari.flyt.isygraving.gateway.config.OPEN_API_RECEIPT_API_KEY_SCHEME
import no.novari.flyt.isygraving.gateway.dispatch.CaseDispatchPayload
import no.novari.flyt.isygraving.gateway.dispatch.DispatchContextService
import no.novari.flyt.isygraving.gateway.instance.model.CaseInstance
import no.novari.flyt.isygraving.gateway.instance.model.CaseStatus
import no.novari.flyt.isygraving.gateway.instance.model.JournalPostInstance
import no.novari.flyt.security.UrlPaths.EXTERNAL_API
import org.springframework.http.HttpStatus
import org.springframework.http.MediaType
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PathVariable
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.server.ResponseStatusException
import io.swagger.v3.oas.annotations.parameters.RequestBody as OpenApiRequestBody

@Tag(name = "Instances", description = "Receive ISY Graving cases and journal posts, and retrieve case status.")
@RestController
@RequestMapping("$EXTERNAL_API/isygraving/instances")
class IsyGravingInstanceController(
    private val caseInstanceProcessor: InstanceProcessor<CaseInstance>,
    private val journalPostInstanceProcessor: InstanceProcessor<JournalPostInstance>,
    private val caseStatusService: CaseStatusService,
    private val dispatchContextService: DispatchContextService,
) {
    @Operation(
        summary = "Get case status",
        description = "Returns the archive case id and system id for an ISY Graving case when a Flyt case exists.",
        responses = [
            ApiResponse(responseCode = "200", description = "Case status found."),
            ApiResponse(
                responseCode = "401",
                description = "Missing or invalid bearer token, or a token from another client.",
                content = [Content()],
            ),
            ApiResponse(
                responseCode = "404",
                description = "No archived case: the instance is unknown, still in progress, or failed.",
                content = [Content()],
            ),
            ApiResponse(responseCode = "500", description = "System error in the gateway.", content = [Content()]),
            ApiResponse(
                responseCode = "502",
                description = "Flyt could not look up the case. Try again later.",
                content = [Content()],
            ),
        ],
    )
    @GetMapping("{sourceApplicationInstanceId}/status")
    fun getCaseStatus(
        @Parameter(description = "The `caseId` the case was sent with.", example = "GT_20260227_1715")
        @PathVariable sourceApplicationInstanceId: String,
    ): ResponseEntity<CaseStatus> =
        caseStatusService
            .getCaseStatus(sourceApplicationInstanceId)
            ?.let { ResponseEntity.ok(it) }
            ?: throw ResponseStatusException(
                HttpStatus.NOT_FOUND,
                "Case with sourceApplicationInstanceId=$sourceApplicationInstanceId could not be found",
            )

    @Operation(
        summary = "Submit case",
        description =
            "Receives an ISY Graving case and maps it to a Flyt instance. When it is archived, Flyt sends a " +
                "receipt to the `callback` URL (see Callbacks).",
        responses = [
            ApiResponse(responseCode = "202", description = "Case accepted for processing.", content = [Content()]),
            ApiResponse(
                responseCode = "400",
                description = "Invalid payload: invalid JSON, or missing or invalid fields, named in `message`.",
                content = [Content()],
            ),
            ApiResponse(
                responseCode = "401",
                description = "Missing or invalid bearer token, or a token from another client.",
                content = [Content()],
            ),
            ApiResponse(responseCode = "413", description = "Request is too large.", content = [Content()]),
            ApiResponse(
                responseCode = "422",
                description = "Case was rejected: no active integration for it.",
                content = [Content()],
            ),
            ApiResponse(
                responseCode = "500",
                description = "System error in the gateway. Send the case again later.",
                content = [Content()],
            ),
        ],
    )
    @Callback(
        name = "archiveReceipt",
        callbackUrlExpression = RECEIPT_URL,
        operation = [
            Operation(
                method = "put",
                summary = "Archive receipt",
                description = RECEIPT_DESCRIPTION,
                security = [SecurityRequirement(name = OPEN_API_RECEIPT_API_KEY_SCHEME)],
                requestBody =
                    OpenApiRequestBody(
                        required = true,
                        content = [
                            Content(
                                mediaType = MediaType.APPLICATION_JSON_VALUE,
                                schema = Schema(implementation = CaseDispatchPayload::class),
                            ),
                        ],
                    ),
                responses = [ApiResponse(responseCode = "2XX", description = "Receipt received.")],
            ),
        ],
    )
    @PostMapping("case")
    fun postCase(
        @Valid @RequestBody caseInstance: CaseInstance,
    ): ResponseEntity<Void> =
        caseInstanceProcessor
            .processInstance(caseInstance)
            .also { dispatchContextService.save(caseInstance) }

    @Operation(
        summary = "Submit journal post",
        description =
            "Receives ISY Graving journal entries for an archived case and maps them to a Flyt instance. When " +
                "it is archived, Flyt sends a receipt to the `callback` URL (see Callbacks).",
        responses = [
            ApiResponse(
                responseCode = "202",
                description = "Journal post accepted for processing.",
                content = [Content()],
            ),
            ApiResponse(
                responseCode = "400",
                description = "Invalid payload: invalid JSON, or missing or invalid fields, named in `message`.",
                content = [Content()],
            ),
            ApiResponse(
                responseCode = "401",
                description = "Missing or invalid bearer token, or a token from another client.",
                content = [Content()],
            ),
            ApiResponse(responseCode = "413", description = "Request is too large.", content = [Content()]),
            ApiResponse(
                responseCode = "422",
                description =
                    "Journal post was rejected: each journal entry needs exactly one document with " +
                        "`mainDocument: true`. Also returned for an invalid `mediaType`, a document Flyt cannot " +
                        "store, or when there is no active integration.",
                content = [Content()],
            ),
            ApiResponse(
                responseCode = "500",
                description = "System error in the gateway. Send the journal post again later.",
                content = [Content()],
            ),
            ApiResponse(
                responseCode = "502",
                description = "Flyt could not store a document. Send the journal post again later.",
                content = [Content()],
            ),
        ],
    )
    @Callback(
        name = "archiveReceipt",
        callbackUrlExpression = RECEIPT_URL,
        operation = [
            Operation(
                method = "put",
                summary = "Archive receipt",
                description = RECEIPT_DESCRIPTION,
                security = [SecurityRequirement(name = OPEN_API_RECEIPT_API_KEY_SCHEME)],
                requestBody =
                    OpenApiRequestBody(
                        required = true,
                        content = [
                            Content(
                                mediaType = MediaType.APPLICATION_JSON_VALUE,
                                schema = Schema(implementation = CaseDispatchPayload::class),
                            ),
                        ],
                    ),
                responses = [ApiResponse(responseCode = "2XX", description = "Receipt received.")],
            ),
        ],
    )
    @PostMapping("journalpost")
    fun postJournalPost(
        @Valid @RequestBody journalPostInstance: JournalPostInstance,
    ): ResponseEntity<Void> =
        journalPostInstanceProcessor
            .also {
                log.atInfo {
                    message = "Received journalpost"
                    payload =
                        mapOf(
                            "caseId" to journalPostInstance.caseId,
                            "archiveCaseId" to journalPostInstance.archiveCaseId,
                            "documents" to (
                                journalPostInstance.journalEntries
                                    .firstOrNull()
                                    ?.documents
                                    ?.size ?: 0
                            ),
                        )
                }
            }.processInstance(journalPostInstance)
            .also {
                log.atInfo {
                    message = "Journalpost processed"
                    payload = mapOf("caseId" to journalPostInstance.caseId)
                }
                dispatchContextService.save(journalPostInstance)
            }

    companion object {
        private val log = KotlinLogging.logger {}

        private const val RECEIPT_URL = "{\$request.body#/callback}"
        private const val RECEIPT_DESCRIPTION =
            "Flyt sends this with HTTP PUT to the `callback` URL when the instance is archived. Network errors and " +
                "5xx, 408 or 429 answers are retried on a schedule; other 4xx answers stop the retries."
    }
}
