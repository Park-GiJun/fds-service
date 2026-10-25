package com.gijun.fds.shared.infrastructure.kafka

import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.SmartInitializingSingleton
import org.springframework.kafka.core.KafkaAdmin

private val log = KotlinLogging.logger {}

data class RequiredTopics(
    val partitionsByTopic: Map<String, Int>,
)

class KafkaTopicVerifier(
    private val admin: KafkaAdmin,
    private val requiredTopics: ObjectProvider<RequiredTopics>,
) : SmartInitializingSingleton {
    override fun afterSingletonsInstantiated() {
        val expected = requiredTopics.ifAvailable?.partitionsByTopic ?: return
        if (expected.isEmpty()) return

        val actual =
            runCatching { admin.describeTopics(*expected.keys.toTypedArray()) }
                .getOrElse { throw IllegalStateException("필수 토픽을 조회하지 못했다 (없는 토픽이 있거나 브로커에 닿지 않는다): ${expected.keys}", it) }
                .mapValues { (_, description) -> description.partitions().size }

        val problems = mismatches(expected, actual)
        check(problems.isEmpty()) {
            "토픽 파티션 수가 계약과 다르다. infra/kafka/create-topics.sh 를 먼저 실행해야 한다 (ADR-0008): ${problems.joinToString()}"
        }
        log.info { "필수 토픽 검증 완료 ${expected.keys}" }
    }

    companion object {
        fun mismatches(
            expected: Map<String, Int>,
            actual: Map<String, Int>,
        ): List<String> =
            expected.mapNotNull { (topic, partitions) ->
                when (val found = actual[topic]) {
                    null -> "$topic: 없음"
                    partitions -> null
                    else -> "$topic: 기대 $partitions, 실제 $found"
                }
            }
    }
}
