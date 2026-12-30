package no.novari.flyt.isygraving.gateway.metadata

import org.springframework.context.annotation.Configuration
import org.springframework.http.MediaType
import org.springframework.http.converter.HttpMessageConverters
import org.springframework.http.converter.json.JacksonJsonHttpMessageConverter
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer
import tools.jackson.core.StreamReadFeature
import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.cfg.CoercionAction
import tools.jackson.databind.cfg.CoercionInputShape
import tools.jackson.databind.type.LogicalType

@Configuration
class MetadataJsonConfiguration : WebMvcConfigurer {
    override fun configureMessageConverters(builder: HttpMessageConverters.ServerBuilder) {
        builder.configureMessageConverters { converter ->
            if (converter is JacksonJsonHttpMessageConverter) {
                val metadataMapper =
                    converter.mapper
                        .rebuild()
                        .enable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                        .disable(DeserializationFeature.ACCEPT_FLOAT_AS_INT)
                        .enable(StreamReadFeature.STRICT_DUPLICATE_DETECTION)
                        .withCoercionConfig(LogicalType.Integer) {
                            it.setCoercion(CoercionInputShape.String, CoercionAction.Fail)
                        }.build()
                converter.registerMappersForType(IsyGravingMetadataRequest::class.java) {
                    it[MediaType.APPLICATION_JSON] = metadataMapper
                }
            }
        }
    }
}
