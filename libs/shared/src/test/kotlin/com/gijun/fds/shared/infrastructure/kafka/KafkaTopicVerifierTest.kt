package com.gijun.fds.shared.infrastructure.kafka

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder

class KafkaTopicVerifierTest :
    FunSpec({
        test("파티션 수가 모두 맞으면 문제가 없다") {
            KafkaTopicVerifier.mismatches(mapOf("a.b.c.v1" to 12), mapOf("a.b.c.v1" to 12)).shouldBeEmpty()
        }

        test("자동 생성으로 파티션 1개짜리가 생겼거나 토픽이 없으면 둘 다 문제로 보고한다") {
            KafkaTopicVerifier.mismatches(
                expected = mapOf("a.b.c.v1" to 12, "a.b.c.v1.DLT" to 12),
                actual = mapOf("a.b.c.v1" to 1),
            ) shouldContainExactlyInAnyOrder listOf("a.b.c.v1: 기대 12, 실제 1", "a.b.c.v1.DLT: 없음")
        }
    })
