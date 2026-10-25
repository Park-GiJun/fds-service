package com.gijun.fds.fakepg.infrastructure.kafka

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.contracts.message.TransactionAuthorizedV1
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.nio.file.Path
import java.time.Instant
import java.util.UUID
import kotlin.io.path.readText
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import org.apache.kafka.clients.producer.MockProducer
import org.apache.kafka.common.errors.TimeoutException
import org.apache.kafka.common.serialization.StringSerializer
import tools.jackson.databind.node.ObjectNode

// 브로커 없이 MockProducer 로 발행 레코드의 모양과 ack 대기를 확인한다. 진짜 브로커 확인은 로컬 compose 에서 한다 (M0 §10).
class KafkaPaymentEventPublisherTest :
    FunSpec({
        // libs/contracts 스냅샷(payment.transaction.authorized.v1.json)의 payload 와 같은 값
        val payload =
            TransactionAuthorizedV1(
                txnId = TxnId("pg_01JAH7Q4ZK3V9X2M5N8P6R1T0W"),
                userId = UserId("u_000123"),
                cardMasked = "****-****-****-1234",
                merchantId = "m_0042",
                mcc = "5732",
                amount = 1_000_000,
                currency = "KRW",
                channel = "ONLINE",
                country = "KR",
                approvedAt = Instant.parse("2026-10-16T05:12:33.120Z"),
            )

        fun mockProducer() = MockProducer(false, null, StringSerializer(), StringSerializer())

        fun snapshot(): ObjectNode {
            val directory = checkNotNull(System.getProperty("fds.contract-snapshots")) { "시스템 속성 fds.contract-snapshots 가 없다" }
            return ContractJson.mapper.readTree(Path.of(directory, "${FakePgKafka.TOPIC}.json").readText()) as ObjectNode
        }

        test("value 는 eventId 를 빼면 contracts 스냅샷과 같다 (occurredAt = approvedAt, producer = fake-pg)") {
            val producer = mockProducer()
            val publisher = KafkaPaymentEventPublisher(producer)

            val publishing = async { publisher.publishTransactionAuthorized(payload) }
            while (producer.history().isEmpty()) delay(1)
            producer.completeNext()
            publishing.await()

            val actual = ContractJson.mapper.readTree(producer.history().single().value()) as ObjectNode
            actual.remove("eventId")
            actual shouldBe snapshot().apply { remove("eventId") }
        }

        test("eventId 는 UUIDv7 이다") {
            val producer = MockProducer(true, null, StringSerializer(), StringSerializer())

            KafkaPaymentEventPublisher(producer).publishTransactionAuthorized(payload)

            val eventId = ContractJson.mapper.readTree(producer.history().single().value())["eventId"].asString()
            UUID.fromString(eventId).version() shouldBe 7
        }

        test("토픽은 payment.transaction.authorized.v1, key 는 userId, timestamp 는 지정하지 않는다") {
            val producer = MockProducer(true, null, StringSerializer(), StringSerializer())

            KafkaPaymentEventPublisher(producer).publishTransactionAuthorized(payload)

            val record = producer.history().single()
            record.topic() shouldBe "payment.transaction.authorized.v1"
            record.key() shouldBe "u_000123"
            record.timestamp() shouldBe null
        }

        test("ack 를 받기 전에는 돌아오지 않는다") {
            val producer = mockProducer()
            val publisher = KafkaPaymentEventPublisher(producer)

            val publishing = async { publisher.publishTransactionAuthorized(payload) }
            while (producer.history().isEmpty()) delay(1)

            publishing.isCompleted shouldBe false
            producer.completeNext()
            publishing.await()
            publishing.isCompleted shouldBe true
        }

        test("ack 대신 오류를 받으면 그 예외를 던진다") {
            val producer = mockProducer()
            val publisher = KafkaPaymentEventPublisher(producer)

            val publishing = async { runCatching { publisher.publishTransactionAuthorized(payload) } }
            while (producer.history().isEmpty()) delay(1)
            producer.errorNext(TimeoutException("브로커 응답 없음"))

            shouldThrow<TimeoutException> { publishing.await().getOrThrow() }
        }
    })
