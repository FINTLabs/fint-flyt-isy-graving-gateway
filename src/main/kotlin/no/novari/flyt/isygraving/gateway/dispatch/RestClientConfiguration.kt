package no.novari.flyt.isygraving.gateway.dispatch

import org.springframework.beans.factory.annotation.Qualifier
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.http.client.ClientHttpRequestFactoryBuilder
import org.springframework.boot.http.client.ClientHttpRequestFactorySettings
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.ClientHttpRequestInterceptor
import org.springframework.security.authentication.AnonymousAuthenticationToken
import org.springframework.security.core.authority.AuthorityUtils
import org.springframework.security.oauth2.client.OAuth2AuthorizedClientManager
import org.springframework.security.oauth2.client.web.client.OAuth2ClientHttpRequestInterceptor
import org.springframework.web.client.RestClient
import java.time.Duration

@Configuration
class RestClientConfiguration {
    @Bean
    fun restClient(
        builder: RestClient.Builder,
        @Value("\${novari.flyt.isy-graving.dispatch.api-key-header:X-API-KEY}") apiKeyHeader: String,
        @Value("\${novari.flyt.isy-graving.dispatch.api-key:}") apiKey: String,
    ): RestClient {
        val apiKeyInterceptor =
            ClientHttpRequestInterceptor { request, body, execution ->
                if (apiKey.isNotBlank()) {
                    request.headers.set(apiKeyHeader, apiKey)
                }
                execution.execute(request, body)
            }

        return builder.requestInterceptor(apiKeyInterceptor).build()
    }

    @Bean
    fun archiveCaseClient(
        builder: RestClient.Builder,
        @Qualifier("internalClientAuthorizedClientManager") authorizedClientManager: OAuth2AuthorizedClientManager,
        requestFactoryBuilder: ClientHttpRequestFactoryBuilder<*>,
        requestFactorySettings: ClientHttpRequestFactorySettings,
        @Value(
            "\${novari.flyt.archive-gateway-url:" +
                "http://fint-flyt-archive-gateway:8080\${server.servlet.context-path:}}",
        )
        baseUrl: String,
    ): ArchiveCaseClient {
        val principal =
            AnonymousAuthenticationToken(
                "anonymous",
                "anonymousUser",
                AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS"),
            )
        val interceptor =
            OAuth2ClientHttpRequestInterceptor(authorizedClientManager).apply {
                setClientRegistrationIdResolver { "archive-gateway" }
                setPrincipalResolver { principal }
            }
        val requestFactory =
            requestFactoryBuilder.build(
                requestFactorySettings.withTimeouts(
                    requestFactorySettings.connectTimeout() ?: Duration.ofSeconds(2),
                    requestFactorySettings.readTimeout() ?: Duration.ofSeconds(5),
                ),
            )

        return ArchiveCaseClient(
            builder
                .baseUrl(baseUrl.trimEnd('/'))
                .requestFactory(requestFactory)
                .requestInterceptor(interceptor)
                .build(),
        )
    }
}
