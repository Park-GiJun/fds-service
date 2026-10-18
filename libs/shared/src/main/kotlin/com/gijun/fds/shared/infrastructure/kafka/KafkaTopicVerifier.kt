package com.gijun.fds.shared.infrastructure.kafka

import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.beans.factory.ObjectProvider
import org.springframework.beans.factory.SmartInitializingSingleton
import org.springframework.kafka.core.KafkaAdmin

private val log = KotlinLogging.logger {}

/**
 * 서비스가 쓰는 토픽과 기대 파티션 수. 서비스가 `libs/contracts`의 `FdsTopics.PARTITIONS`에서 골라 빈으로 정의한다.
 * shared 는 토픽 이름을 모른다 (도메인 지식 금지).
 */
data class RequiredTopics(
    val partitionsByTopic: Map<String, Int>,
)

/**
 * 기동할 때 필수 토픽이 **있는지, 파티션 수가 맞는지** 검사하고 다르면 부팅을 실패시킨다 (ADR-0008).
 *
 * 홈서버 브로커는 토픽 자동 생성이 켜져 있고 기본 파티션이 1 이다. 생성 스크립트보다 앱이 먼저 토픽을 건드리면
 * 파티션 1개짜리가 생기고, 그대로 운영하면 사용자 순서 보장과 병렬도가 조용히 깨진다.
 */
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
        /** 기대값과 실제값이 다른 토픽을 사람이 읽을 수 있는 문장으로 돌려준다. */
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
