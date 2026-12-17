package no.novari.flyt.isygraving.gateway.instance.model

import io.swagger.v3.oas.annotations.media.Schema
import jakarta.validation.Valid
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotEmpty
import no.novari.flyt.gateway.instance.validation.constraints.ValidBase64

@Schema(description = "ISY Graving journal entries for an archived case.")
data class JournalPostInstance(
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
        example = "https://localhost:5001/Case/Public/SetArchiveJournalPostReference",
    )
    @field:NotBlank val callback: String,
    @field:Schema(
        description =
            "Archive case id (saksnummer) of the case to add the journalpost to, from the receipt for the case. " +
                "",
        example = "2026/123",
    )
    @field:NotBlank val archiveCaseId: String,
    @field:Schema(description = "Recipients of the journalpost.")
    @field:NotEmpty
    @field:Valid val recipients: List<Recipient>,
    @field:Schema(description = "Journal entries, each with its own documents.")
    @field:NotEmpty
    @field:Valid val journalEntries: List<JournalEntry>,
)

@Schema(description = "A journal entry and its documents.")
data class JournalEntry(
    @field:Schema(description = "Journalpost type: `I` (incoming) or `U` (outgoing).", example = "I")
    @field:NotBlank val documentType: String,
    @field:Schema(title = "Dokumenttypebeskrivelse", example = "Inngående")
    val documentTypeDescription: String? = null,
    @field:Schema(description = "Documents. Exactly one must have `mainDocument: true`.")
    @field:NotEmpty
    @field:Valid val documents: List<Document>,
    @field:Schema(description = "Description supplied by ISY Graving for this journal entry.")
    val description: String? = null,
)

@Schema(description = "Recipient of the journalpost.")
data class Recipient(
    @field:Schema(description = "Name.", example = "AmiciviASta")
    @field:NotBlank val name: String,
    @field:Schema(description = "Postal address.", example = "Slielunden 31 F")
    @field:NotBlank val address: String,
    @field:Schema(description = "Postal code.", example = "1523")
    @field:NotBlank val postalCode: String,
    @field:Schema(description = "Postal town.", example = "Moss")
    @field:NotBlank val city: String,
    @field:Schema(description = "Organization number.", example = "998736080")
    @field:NotBlank val organizationNumber: String,
)

@Schema(description = "A document in a journal entry.")
data class Document(
    @field:Schema(description = "Document title.", example = "Arkivdokument")
    @field:NotBlank val title: String,
    @field:Schema(description = "File name.", example = "2026-03-13 GT_20260227_1715.docx")
    @field:NotBlank val fileName: String,
    @field:Schema(description = "Tags from ISY Graving.")
    val tags: List<String>? = null,
    @field:Schema(
        description =
            "Whether this is the main document. Mark exactly one per journal entry. Journal posts with " +
                "more than one main document per journal entry are rejected with 422.",
        example = "true",
    )
    val mainDocument: Boolean,
    @field:Schema(description = "Date the document was last changed.", example = "2026-03-13")
    @field:NotBlank val lastModified: String,
    @field:Schema(description = "Document status in ISY Graving.", example = "status.beviljat")
    @field:NotBlank val status: String,
    @field:Schema(
        description = "Media type of the file.",
        example = "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    )
    @field:NotBlank val mediaType: String,
    @field:Schema(description = "File content, Base64-encoded.", example = "ZmlsZQ==")
    @field:NotBlank
    @field:ValidBase64 val documentBase64: String,
)
