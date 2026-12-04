package no.novari.flyt.isygraving.gateway.dispatch.kafka

import no.novari.flyt.isygraving.gateway.dispatch.CaseDispatchService
import no.novari.flyt.kafka.instanceflow.headers.INSTANCE_FLOW_HEADERS_KEY
import no.novari.flyt.kafka.instanceflow.headers.InstanceFlowHeaders
import no.novari.kafka.starter.topic.EventCleanupFrequency
import no.novari.kafka.starter.topic.EventTopicConfig
import no.novari.kafka.starter.topic.EventTopicName
import no.novari.kafka.starter.topic.KafkaTopics
import org.apache.kafka.clients.admin.NewTopic
import org.springframework.beans.factory.annotation.Value
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.kafka.listener.CommonErrorHandler
import org.springframework.kafka.listener.DefaultErrorHandler
import org.springframework.messaging.handler.annotation.Header
import org.springframework.stereotype.Component
import org.springframework.util.backoff.FixedBackOff
import java.time.Duration

@Configuration
@ConditionalOnProperty(prefix = "novari.flyt.isy-graving.dispatch", name = ["enabled"], matchIfMissing = true)
class InstanceDispatchedConsumerConfiguration {
    @Bean
    fun instanceDispatchedTopic(topics: KafkaTopics): EventTopicName = topics.event("instance-dispatched")

    /** Created or updated at startup, as fint-kafka 6 did with `createOrModifyTopic`. */
    @Bean
    fun instanceDispatchedTopicCreation(
        topics: KafkaTopics,
        instanceDispatchedTopic: EventTopicName,
    ): NewTopic =
        topics.newTopic(
            instanceDispatchedTopic,
            EventTopicConfig(
                retention = Duration.ofDays(7),
                cleanupFrequency = EventCleanupFrequency.NORMAL,
                partitions = 1,
            ),
        )

    /**
     * The app's only listener, so this replaces the starter's default for it: the retries from fint-kafka 6, and the
     * offset of a record that still fails is not committed.
     */
    @Bean
    fun kafkaErrorHandler(
        @Value($$"${novari.flyt.isy-graving.dispatch.retry-interval:10s}") retryInterval: Duration,
        @Value($$"${novari.flyt.isy-graving.dispatch.retry-attempts:3}") retryAttempts: Long,
    ): CommonErrorHandler =
        DefaultErrorHandler(FixedBackOff(retryInterval.toMillis(), retryAttempts)).apply { isAckAfterHandle = false }
}

/** Starts the dispatch of the receipt to ISY Graving. Only the instance flow header is read. */
@Component
@ConditionalOnProperty(prefix = "novari.flyt.isy-graving.dispatch", name = ["enabled"], matchIfMissing = true)
class InstanceDispatchedListener(
    private val caseDispatchService: CaseDispatchService,
) {
    @KafkaListener(topics = ["#{@instanceDispatchedTopic.name}"])
    fun on(
        @Header(INSTANCE_FLOW_HEADERS_KEY) instanceFlowHeaders: InstanceFlowHeaders,
    ) = caseDispatchService.handleInstanceDispatched(instanceFlowHeaders)
}
