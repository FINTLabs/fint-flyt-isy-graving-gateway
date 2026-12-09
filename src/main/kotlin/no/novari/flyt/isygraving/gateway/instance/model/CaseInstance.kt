package no.novari.flyt.isygraving.gateway.instance.model

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.constraints.NotBlank

@Schema(description = "An ISY Graving case.")
data class CaseInstance(
    @field:Schema(description = "ISY Graving tenant the case belongs to.", example = "more_romsdal")
    @field:NotBlank val tenant: String,
    @field:Schema(description = "Internal id of the case in ISY Graving.", example = "1715")
    @field:NotBlank val id: String,
    @field:Schema(
        description =
            "Case number in ISY Graving. Used as the instance id in Flyt, in the status lookup and in the receipt. " +
                "",
        example = "GT_20260227_1715",
    )
    @field:NotBlank val caseId: String,
    @field:Schema(description = "Case type.", example = "Gravetillatelse")
    @field:NotBlank val caseType: String,
    @field:Schema(description = "Business area.", example = "Gravetillatelse")
    @field:NotBlank val businessArea: String,
    @field:Schema(description = "Subtype of the business area.", example = "Graving i veibanen")
    @field:NotBlank val businessAreaType: String,
    @field:Schema(
        description = "GUID of the case in ISY Graving. Returned in the receipt so ISY Graving can match it.",
        example = "d1aa088b-f3a7-438f-bf4f-be6cc74ac5d6",
    )
    @field:NotBlank val caseArchiveGuid: String,
    @field:Schema(description = "Municipality where the work takes place.", example = "Birkenes")
    @field:NotBlank val municipalityName: String,
    @field:Schema(description = "Road reference (vegreferanse), short form.", example = "FV3750")
    @field:NotBlank val locationReference: String,
    @field:Schema(
        description = "Full road reference with section, subsection and metre.",
        example = "FV3750 S1D1 m4435",
    )
    @field:NotBlank val locationReferenceFull: String,
    @field:Schema(description = "Road reference formatted for display.", example = "Fv.3750")
    @field:NotBlank val locationReferenceFormatted: String,
    @field:Schema(description = "Street name.", example = "Urdalsveien")
    @field:NotBlank val streetName: String,
    @field:Schema(description = "Date the case was registered, `yyyy-MM-dd`.", example = "2026-03-13")
    @field:NotBlank val caseDate: String,
    @field:Schema(description = "Year of the case.", example = "2026")
    @field:NotBlank val caseYear: String,
    @field:Schema(description = "Email of the case officer in ISY Graving.", example = "admin@isycase.isy.se")
    @field:NotBlank val caseResponsible: String,
    @field:Schema(description = "Status key in ISY Graving.", example = "status.beviljat")
    @field:NotBlank val status: String,
    @field:Schema(description = "Status name.", example = "Innvilget")
    @field:NotBlank val statusName: String,
    @field:Schema(
        description = "URL Flyt sends the archive receipt to with HTTP PUT when the instance is archived.",
        example = "https://localhost:5001/Case/Public/SetArchiveCaseReference",
    )
    @field:NotBlank val callback: String,
)
