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

/**
 * 모든 FDS 리스너가 공유하는 Kafka 규칙 (ADR-0009, CLAUDE.md Kafka 규칙).
 *
 * Boot 가 만드는 기본 리스너 팩토리에 아래 두 빈을 꽂는다 (팩토리를 새로 정의하지 않는다).
 * - [ContainerCustomizer]: **AckMode.MANUAL** 강제. 설정 파일 값과 상관없이 코드로 고정한다
 * - [CommonErrorHandler]: 레코드 오류는 지수 백오프 후 `{topic}.DLT`, [NonRetryableRecordException]은 바로 DLT,
 *   [InfrastructureUnavailableException]은 DLT 없이 끝없이 재시도
 *
 * Boot 의 `KafkaAutoConfiguration` **뒤에** 평가해야 `KafkaOperations` · `KafkaAdmin` 빈이 있어 `@ConditionalOnBean`이 성립한다
 * (앞에 두면 에러 핸들러·토픽 검증기가 조용히 빠진다 — M0 S3 에서 발견). 우리 빈은 Boot 기본 리스너 팩토리가 생성 시점에
 * ObjectProvider 로 찾아 쓰므로 뒤에 등록해도 적용된다.
 */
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
                    null // 기본(recordErrorBackOff) 사용
                }
            }
        }

    /** 기동할 때 필수 토픽의 존재와 파티션 수를 검사한다. 서비스가 [RequiredTopics] 빈을 정의했을 때만 동작한다. */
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
