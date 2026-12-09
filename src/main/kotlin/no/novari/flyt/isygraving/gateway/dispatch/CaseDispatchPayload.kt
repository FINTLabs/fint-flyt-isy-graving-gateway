package no.novari.flyt.isygraving.gateway.dispatch

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "Archive receipt Flyt sends to the `callback` URL.")
data class CaseDispatchPayload(
    @field:Schema(description = "As sent in the instance.", example = "more_romsdal")
    val tenant: String,
    @field:Schema(description = "As sent in the instance.", example = "GT_20260227_1715")
    val caseId: String,
    @field:Schema(description = "As sent in the instance.", example = "d1aa088b-f3a7-438f-bf4f-be6cc74ac5d6")
    val caseArchiveGuid: String,
    @field:Schema(
        description = "Archive case id. For a journalpost: the archive id of the journalpost.",
        example = "2026/123",
    )
    val archiveCaseId: String,
    @field:Schema(
        description = "System id of the case in the archive, or `null` if the lookup failed.",
        example = "00123",
    )
    val archiveCaseSystemId: String? = null,
)
