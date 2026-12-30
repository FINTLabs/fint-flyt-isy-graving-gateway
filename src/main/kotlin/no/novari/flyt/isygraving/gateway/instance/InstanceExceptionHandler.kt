package no.novari.flyt.isygraving.gateway.instance

import no.novari.flyt.gateway.instance.error.GatewayExceptionHandler
import no.novari.flyt.isygraving.gateway.metadata.IsyGravingMetadataController
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpStatus
import org.springframework.http.HttpStatusCode
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.validation.FieldError
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.RestControllerAdvice
import org.springframework.web.context.request.ServletWebRequest
import org.springframework.web.context.request.WebRequest
import tools.jackson.core.JacksonException
import tools.jackson.databind.exc.InvalidNullException
import tools.jackson.databind.exc.MismatchedInputException
import tools.jackson.databind.exc.UnrecognizedPropertyException

/**
 * Clearer 400 messages for ISY Graving than gateway-starter's: the invalid fields by name, and the JSON parse error
 * with a hint for unquoted URLs. Everything else, such as a 502 from file-service, is answered by the starter's
 * [GatewayExceptionHandler]. Ordered first, so it wins over the starter's default advice.
 */
@RestControllerAdvice(assignableTypes = [IsyGravingInstanceController::class, IsyGravingMetadataController::class])
@Order(Ordered.HIGHEST_PRECEDENCE)
class InstanceExceptionHandler : GatewayExceptionHandler() {
    override fun handleMethodArgumentNotValid(
        ex: MethodArgumentNotValidException,
        headers: HttpHeaders,
        status: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any> {
        val errors =
            ex.bindingResult.allErrors.joinToString("; ") { error ->
                val name = (error as? FieldError)?.field ?: error.objectName
                "$name: ${error.defaultMessage ?: "Invalid value"}"
            }
        return badRequest("Invalid request. Missing required fields or invalid values: $errors", request)
    }

    override fun handleHttpMessageNotReadable(
        ex: HttpMessageNotReadableException,
        headers: HttpHeaders,
        status: HttpStatusCode,
        request: WebRequest,
    ): ResponseEntity<Any> {
        val cause = ex.cause as? JacksonException ?: ex.mostSpecificCause
        val detail = describeInvalidJson(cause).take(500)
        val hint =
            if (detail.contains("Unrecognized token 'http")) {
                " String values must be quoted, e.g. \"https://...\"."
            } else {
                ""
            }
        return badRequest("Invalid JSON: $detail$hint", request)
    }

    private fun describeInvalidJson(cause: Throwable): String =
        when (cause) {
            is UnrecognizedPropertyException -> {
                "Unknown field: ${cause.fieldPath().ifEmpty { cause.propertyName }}"
            }

            is InvalidNullException -> {
                val field = cause.fieldPath().ifEmpty { cause.propertyName?.simpleName ?: "Request body" }
                "$field: missing or null value"
            }

            is MismatchedInputException -> {
                "Invalid value at ${cause.fieldPath().ifEmpty { "request body" }}"
            }

            else -> {
                cause.message ?: "Unable to parse JSON."
            }
        }

    private fun JacksonException.fieldPath(): String =
        buildString {
            path.forEach { reference ->
                val property = reference.propertyName
                if (property != null) {
                    if (isNotEmpty()) append('.')
                    append(property)
                } else if (reference.index >= 0) {
                    append('[').append(reference.index).append(']')
                }
            }
        }

    private fun badRequest(
        message: String,
        request: WebRequest,
    ): ResponseEntity<Any> =
        buildError(HttpStatus.BAD_REQUEST, message, (request as ServletWebRequest).request.requestURI)
}
