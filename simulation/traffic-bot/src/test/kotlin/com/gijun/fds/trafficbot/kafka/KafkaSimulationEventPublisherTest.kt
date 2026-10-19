package com.gijun.fds.trafficbot.kafka

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.contracts.FdsTopics
import com.gijun.fds.contracts.message.GroundTruthRecordedV1
import com.gijun.fds.contracts.message.RunStartedV1
import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.contracts.vo.SimulationPhase
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.trafficbot.TrafficBotFixtures
import com.gijun.fds.trafficbot.id.EventIdGenerator
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import java.time.Clock
import java.time.ZoneOffset
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import org.apache.kafka.clients.producer.MockProducer
import org.apache.kafka.common.serialization.StringSerializer

class KafkaSimulationEventPublisherTest :
    FunSpec({
        val clock = Clock.fixed(TrafficBotFixtures.T0, ZoneOffset.UTC)
        val runId = "0199f000-0000-7000-8000-000000000001"

        fun publisher(producer: MockProducer<String, String>) = KafkaSimulationEventPublisher(producer, EventIdGenerator(clock), clock)

        test("정답은 userId 키로 계약 envelope 에 담아 발행하고 레코드 timestamp 를 지정하지 않는다") {
            val producer = MockProducer(true, null, StringSerializer(), StringSerializer())
            val event = GroundTruthRecordedV1(runId, SimulationPhase.CATCH_UP, TxnId("pg_1"), Scenario.SPIKE_10X, true)

            publisher(producer).publishGroundTruthRecorded(UserId("u_000001"), event)

            val record = producer.history().single()
            record.topic() shouldBe FdsTopics.GROUND_TRUTH_RECORDED_V1
            record.key() shouldBe "u_000001"
            record.timestamp().shouldBeNull()
            val envelope = ContractJson.readEnvelope<GroundTruthRecordedV1>(record.value())
            envelope.eventType shouldBe "sim.ground-truth.recorded"
            envelope.schemaVersion shouldBe 1
            envelope.producer shouldBe "traffic-bot"
            envelope.payload shouldBe event
        }

        test("실행 명세는 runId 키로 발행한다") {
            val producer = MockProducer(true, null, StringSerializer(), StringSerializer())
            val event = TrafficBotFixtures.spec().toRunStartedV1(runId, faultsEnabled = false, startedAt = TrafficBotFixtures.T0)

            publisher(producer).publishRunStarted(event)

            val record = producer.history().single()
            record.topic() shouldBe FdsTopics.RUN_STARTED_V1
            record.key() shouldBe runId
            ContractJson.readEnvelope<RunStartedV1>(record.value()).payload shouldBe event
        }

        test("브로커 ack 를 받을 때까지 돌아오지 않고, 실패하면 예외를 던진다") {
            val producer = MockProducer(false, null, StringSerializer(), StringSerializer())
            val event = GroundTruthRecordedV1(runId, SimulationPhase.CATCH_UP, TxnId("pg_1"), Scenario.NORMAL, false)

            coroutineScope {
                val pending = async { publisher(producer).publishGroundTruthRecorded(UserId("u_000001"), event) }
                while (producer.history().isEmpty()) delay(1)
                pending.isCompleted shouldBe false
                producer.completeNext()
                pending.await()
            }

            coroutineScope {
                val failing = async { runCatching { publisher(producer).publishGroundTruthRecorded(UserId("u_000001"), event) } }
                while (producer.history().size < 2) delay(1)
                producer.errorNext(RuntimeException("broker down"))
                shouldThrow<RuntimeException> { failing.await().getOrThrow() }
            }
        }
    })
