package com.gijun.fds.contracts

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class FdsTopicsTest :
    FunSpec({
        test("eventType 은 토픽 이름에서 .v<N> 을 뺀 것이다") {
            FdsTopics.eventTypeOf(FdsTopics.ALERT_CASE_LABELED_V1) shouldBe "fds.alert-case.labeled"
        }

        test("schemaVersion 은 토픽의 v<N> 과 같다") {
            FdsTopics.schemaVersionOf(FdsTopics.TRANSACTION_AUTHORIZED_V1) shouldBe 1
        }

        test("버전이 없는 토픽 이름은 받지 않는다") {
            shouldThrow<IllegalArgumentException> { FdsTopics.eventTypeOf("fds.alert.raised") }
        }

        test("DLT 이름은 spring-kafka 기본 접미사를 붙인 것이다") {
            FdsTopics.dltOf(FdsTopics.ALERT_RAISED_V1) shouldBe "fds.alert.raised.v1.DLT"
        }

        test("모든 토픽 상수에 파티션 수가 정해져 있다") {
            val declared =
                FdsTopics::class.java.declaredFields
                    .filter { it.type == String::class.java && it.name.endsWith("_V1") }
                    .map { it.get(null) as String }
                    .toSet()

            FdsTopics.PARTITIONS.keys shouldBe declared
        }
    })
