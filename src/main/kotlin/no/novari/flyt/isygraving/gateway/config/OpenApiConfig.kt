package no.novari.flyt.isygraving.gateway.config

import io.swagger.v3.oas.annotations.OpenAPIDefinition
import io.swagger.v3.oas.annotations.enums.SecuritySchemeType
import io.swagger.v3.oas.annotations.info.Info
import io.swagger.v3.oas.annotations.security.SecurityRequirement
import io.swagger.v3.oas.annotations.security.SecurityScheme
import org.springframework.context.annotation.Configuration

private const val OPEN_API_BEARER_AUTH_SCHEME = "bearerAuth"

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
class OpenApiConfig
