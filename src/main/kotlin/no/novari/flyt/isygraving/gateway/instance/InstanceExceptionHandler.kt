package no.novari.flyt.isygraving.gateway.instance

import jakarta.servlet.http.HttpServletRequest
import no.novari.flyt.gateway.instance.error.ErrorResponse
import org.springframework.core.Ordered
import org.springframework.core.annotation.Order
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.http.converter.HttpMessageNotReadableException
import org.springframework.validation.FieldError
import org.springframework.web.bind.MethodArgumentNotValidException
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice
import java.time.OffsetDateTime

/**
 * Clearer 400 messages for ISY Graving than gateway-starter's: the invalid fields by name, and the JSON parse error
 * with a hint for unquoted URLs. Same [ErrorResponse] body. Ordered first, so it wins over the starter's handler.
 */
@RestControllerAdvice(assignableTypes = [IsyGravingInstanceController::class])
@Order(Ordered.HIGHEST_PRECEDENCE)
class InstanceExceptionHandler {
    @ExceptionHandler(MethodArgumentNotValidException::class)
    fun handleValidationException(
        ex: MethodArgumentNotValidException,
        request: HttpServletRequest,
    ): ResponseEntity<ErrorResponse> {
        val errors =
            ex.bindingResult.allErrors.joinToString("; ") { error ->
                val name = (error as? FieldError)?.field ?: error.objectName
                "$name: ${error.defaultMessage ?: "Invalid value"}"
            }
        return badRequest("Invalid request. Missing required fields or invalid values: $errors", request)
    }

    @ExceptionHandler(HttpMessageNotReadableException::class)
    fun handleJsonParseException(
        ex: HttpMessageNotReadableException,
        request: HttpServletRequest,
    ): ResponseEntity<ErrorResponse> {
        val detail = ex.mostSpecificCause.message?.take(500) ?: "Unable to parse JSON."
        val hint =
            if (detail.contains("Unrecognized token 'http")) {
                " String values must be quoted, e.g. \"https://...\"."
            } else {
                ""
            }
        return badRequest("Invalid JSON: $detail$hint", request)
    }

    private fun badRequest(
        message: String,
        request: HttpServletRequest,
    ): ResponseEntity<ErrorResponse> =
        ResponseEntity.badRequest().body(
            ErrorResponse(
                timestamp = OffsetDateTime.now(),
                status = HttpStatus.BAD_REQUEST.value(),
                error = HttpStatus.BAD_REQUEST.reasonPhrase,
                message = message,
                path = request.requestURI,
            ),
        )
}
