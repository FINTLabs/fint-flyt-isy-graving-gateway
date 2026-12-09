package no.novari.flyt.isygraving.gateway.instance.model

import io.swagger.v3.oas.annotations.media.Schema

@Schema(description = "Status of an archived ISY Graving case.")
data class CaseStatus(
    @field:Schema(description = "Archive case id (saksnummer).", example = "2026/123")
    val archiveCaseId: String,
    @field:Schema(
        description = "System id of the case in the archive, or `null` when it is not available.",
        example = "00123",
    )
    val archiveCaseSystemId: String?,
)
