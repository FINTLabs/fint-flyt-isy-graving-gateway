package no.novari.flyt.isygraving.gateway.metadata

import no.novari.flyt.gateway.metadata.model.InstanceMetadataContent
import org.springframework.validation.Errors
import org.springframework.validation.Validator

internal object IsyGravingMetadataValidator : Validator {
    override fun supports(clazz: Class<*>): Boolean = clazz == IsyGravingMetadataRequest::class.java

    override fun validate(
        target: Any,
        errors: Errors,
    ) {
        val request = target as IsyGravingMetadataRequest
        validateLength(request.integrationDisplayName, "integrationDisplayName", errors)
        request.sourceApplicationIntegrationUri?.let { validateLength(it, "sourceApplicationIntegrationUri", errors) }
        if (!validateContent(request.instanceMetadata, "instanceMetadata", errors)) {
            errors.rejectValue("instanceMetadata", "EmptyMetadata", "must contain at least one field")
        }
    }

    private fun validateContent(
        content: InstanceMetadataContent,
        path: String,
        errors: Errors,
        keys: MutableSet<String> = mutableSetOf(),
    ): Boolean {
        var hasFields = content.instanceValueMetadata.isNotEmpty()
        content.instanceValueMetadata.forEachIndexed { index, field ->
            val fieldPath = "$path.instanceValueMetadata[$index]"
            validateKey(field.key, fieldPath, keys, errors)
            validateRequiredText(field.displayName, "$fieldPath.displayName", errors)
        }
        content.instanceObjectCollectionMetadata.forEachIndexed { index, collection ->
            val collectionPath = "$path.instanceObjectCollectionMetadata[$index]"
            validateKey(collection.key, collectionPath, keys, errors)
            validateRequiredText(collection.displayName, "$collectionPath.displayName", errors)
            if (validateContent(collection.objectMetadata, "$collectionPath.objectMetadata", errors)) {
                hasFields = true
            }
        }
        content.categories.forEachIndexed { index, category ->
            val categoryPath = "$path.categories[$index]"
            validateRequiredText(category.displayName, "$categoryPath.displayName", errors)
            // Categories group fields for display within the same mapped object.
            if (validateContent(category.content, "$categoryPath.content", errors, keys)) {
                hasFields = true
            }
        }
        return hasFields
    }

    private fun validateKey(
        key: String,
        path: String,
        keys: MutableSet<String>,
        errors: Errors,
    ) {
        if (validateRequiredText(key, "$path.key", errors) && !keys.add(key)) {
            errors.rejectValue("$path.key", "DuplicateKey", "duplicate key '$key' in the same object")
        }
    }

    private fun validateRequiredText(
        value: String,
        path: String,
        errors: Errors,
    ): Boolean {
        if (value.isBlank()) {
            errors.rejectValue(path, "NotBlank", "must not be blank")
            return false
        }
        return validateLength(value, path, errors)
    }

    private fun validateLength(
        value: String,
        path: String,
        errors: Errors,
    ): Boolean {
        if (Character.codePointCount(value, 0, value.length) > MAX_METADATA_TEXT_LENGTH) {
            errors.rejectValue(path, "MaxLength", "must be at most $MAX_METADATA_TEXT_LENGTH characters")
            return false
        }
        return true
    }
}

// Matches the varchar columns in intgr-conf-service's discovery schema.
internal const val MAX_METADATA_TEXT_LENGTH = 255
