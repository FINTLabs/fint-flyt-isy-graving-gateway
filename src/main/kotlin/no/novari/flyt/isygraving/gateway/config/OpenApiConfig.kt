package no.novari.flyt.isygraving.gateway.config

import io.swagger.v3.oas.annotations.OpenAPIDefinition
import io.swagger.v3.oas.annotations.enums.SecuritySchemeIn
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType
import io.swagger.v3.oas.annotations.info.Info
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.security.SecurityScheme
import org.springframework.context.annotation.Configuration

private const val OPEN_API_BEARER_AUTH_SCHEME = "bearerAuth"

/** Flyt sends this API key in the archive receipt to ISY Graving. */
const val OPEN_API_RECEIPT_API_KEY_SCHEME = "receiptApiKey"

@Configuration
@OpenAPIDefinition(
    info =
        Info(
            title = "ISY Graving Gateway API",
            description = "External API for submitting ISY Graving cases and journal posts.",
            version = "v1",
        ),
    security = [SecurityRequirement(name = OPEN_API_BEARER_AUTH_SCHEME)],
)
@SecurityScheme(
    name = OPEN_API_BEARER_AUTH_SCHEME,
    type = SecuritySchemeType.HTTP,
    scheme = "bearer",
)
@SecurityScheme(
    name = OPEN_API_RECEIPT_API_KEY_SCHEME,
    type = SecuritySchemeType.APIKEY,
    `in` = SecuritySchemeIn.HEADER,
    paramName = "X-API-KEY",
    description = "API key Flyt sends in the archive receipt to ISY Graving. Not used for calls to this API.",
)
class OpenApiConfig
