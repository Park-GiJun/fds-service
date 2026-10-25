package com.gijun.fds.shared.infrastructure.kafka

import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.beans.factory.ObjectProvider
import org.springframework.boot.autoconfigure.AutoConfiguration
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass
import org.springframework.boot.kafka.autoconfigure.KafkaAutoConfiguration
import org.springframework.context.annotation.Bean
import org.springframework.kafka.config.ContainerCustomizer
import org.springframework.kafka.core.KafkaAdmin
import org.springframework.kafka.core.KafkaOperations
import org.springframework.kafka.listener.CommonErrorHandler
import org.springframework.kafka.listener.ConcurrentMessageListenerContainer
import org.springframework.kafka.listener.ContainerProperties
import org.springframework.kafka.listener.DeadLetterPublishingRecoverer
import org.springframework.kafka.listener.DefaultErrorHandler
import org.springframework.util.backoff.BackOff
import org.springframework.util.backoff.ExponentialBackOff
import org.springframework.util.backoff.FixedBackOff

private val log = KotlinLogging.logger {}

@AutoConfiguration(after = [KafkaAutoConfiguration::class])
@ConditionalOnClass(KafkaOperations::class)
class FdsKafkaAutoConfiguration {
    @Bean
    fun fdsManualAckCustomizer(): ContainerCustomizer<Any, Any, ConcurrentMessageListenerContainer<Any, Any>> =
        ContainerCustomizer { container ->
            container.containerProperties.ackMode = ContainerProperties.AckMode.MANUAL
        }

    @Bean
    @ConditionalOnBean(KafkaOperations::class)
    fun fdsKafkaErrorHandler(template: KafkaOperations<*, *>): CommonErrorHandler =
        DefaultErrorHandler(DeadLetterPublishingRecoverer(template), recordErrorBackOff()).apply {
            addNotRetryableExceptions(NonRetryableRecordException::class.java)
            setBackOffFunction { record, exception ->
                if (exception.hasCause<InfrastructureUnavailableException>()) {
                    log.warn { "인프라 장애로 재시도 topic=${record.topic()} partition=${record.partition()} offset=${record.offset()}" }
                    INFRASTRUCTURE_BACK_OFF
                } else {
                    null
                }
            }
        }

    @Bean
    @ConditionalOnBean(KafkaAdmin::class)
    fun fdsKafkaTopicVerifier(
        admin: KafkaAdmin,
        requiredTopics: ObjectProvider<RequiredTopics>,
    ): KafkaTopicVerifier = KafkaTopicVerifier(admin, requiredTopics)

    private fun recordErrorBackOff(): BackOff =
        ExponentialBackOff(INITIAL_INTERVAL_MS, MULTIPLIER).apply {
            maxInterval = MAX_INTERVAL_MS
            maxAttempts = MAX_RECORD_RETRIES
        }

    private inline fun <reified T : Throwable> Throwable.hasCause(): Boolean =
        generateSequence(this) { it.cause.takeIf { cause -> cause !== it } }.any { it is T }

    private companion object {
        const val INITIAL_INTERVAL_MS = 500L
        const val MULTIPLIER = 2.0
        const val MAX_INTERVAL_MS = 10_000L
        const val MAX_RECORD_RETRIES = 5L
        val INFRASTRUCTURE_BACK_OFF = FixedBackOff(5_000L, FixedBackOff.UNLIMITED_ATTEMPTS)
    }
}
