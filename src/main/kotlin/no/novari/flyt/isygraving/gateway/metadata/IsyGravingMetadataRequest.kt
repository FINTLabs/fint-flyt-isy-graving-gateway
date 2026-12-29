package no.novari.flyt.isygraving.gateway.metadata

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.Pattern
import jakarta.validation.constraints.Positive
import no.novari.flyt.gateway.metadata.model.InstanceMetadataContent

// Existing metadata files may include the source application ID. The gateway supplies its own ID when forwarding.
@JsonIgnoreProperties("sourceApplicationId")
data class IsyGravingMetadataRequest(
    @field:Pattern(regexp = "^(case|journalpost)$", message = "must be case or journalpost")
    val sourceApplicationIntegrationId: String,
    @field:NotBlank
    val integrationDisplayName: String,
    @field:Positive
    val version: Long,
    val instanceMetadata: InstanceMetadataContent,
    val sourceApplicationIntegrationUri: String? = null,
)
