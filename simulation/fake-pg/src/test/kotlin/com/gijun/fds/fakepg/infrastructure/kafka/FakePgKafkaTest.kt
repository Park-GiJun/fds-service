package com.gijun.fds.fakepg.infrastructure.kafka

import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.FunSpec
import java.net.ServerSocket

// 설정 검증과 파티션 수 확인 규칙. 진짜 브로커가 필요한 토픽 조회는 로컬 compose 에서 확인한다 (M0 §10).
class FakePgKafkaTest :
    FunSpec({
        val settings =
            FakePgKafka.Settings(
                bootstrapServers = "localhost:9094",
                acks = "all",
                enableIdempotence = true,
                lingerMs = 5,
                requestTimeoutMs = 5_000,
                deliveryTimeoutMs = 10_000,
                maxBlockMs = 5_000,
            )

        test("acks 가 all 이 아니면 거부한다") {
            shouldThrow<IllegalArgumentException> { settings.copy(acks = "1") }
        }

        test("idempotence 가 꺼져 있으면 거부한다") {
            shouldThrow<IllegalArgumentException> { settings.copy(enableIdempotence = false) }
        }

        test("delivery-timeout-ms 가 linger-ms + request-timeout-ms 보다 작으면 거부한다") {
            shouldThrow<IllegalArgumentException> { settings.copy(deliveryTimeoutMs = 5_004) }
            shouldNotThrowAny { settings.copy(deliveryTimeoutMs = 5_005) }
        }

        test("bootstrap-servers 가 비어 있으면 거부한다") {
            shouldThrow<IllegalArgumentException> { settings.copy(bootstrapServers = " ") }
        }

        test("파티션 수가 FdsTopics.PARTITIONS 와 같으면 통과한다") {
            shouldNotThrowAny { FakePgKafka.requirePartitions(FakePgKafka.TOPIC, 12) }
        }

        test("파티션 수가 다르면 기동을 멈춘다 (자동 생성된 1 파티션 토픽)") {
            shouldThrow<IllegalStateException> { FakePgKafka.requirePartitions(FakePgKafka.TOPIC, 1) }
        }

        test("브로커에 접속할 수 없으면 connect 가 기동 시점에 실패한다") {
            val closedPort = ServerSocket(0).use { it.localPort }
            val unreachable = settings.copy(bootstrapServers = "localhost:$closedPort", requestTimeoutMs = 1_000, deliveryTimeoutMs = 1_005)

            shouldThrowAny { FakePgKafka.connect(unreachable) }
        }
    })
