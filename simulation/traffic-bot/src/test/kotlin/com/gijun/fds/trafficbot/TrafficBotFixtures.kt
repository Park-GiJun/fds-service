package com.gijun.fds.trafficbot

import com.gijun.fds.contracts.message.GroundTruthRecordedV1
import com.gijun.fds.contracts.message.RunStartedV1
import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.trafficbot.config.TrafficBotSettings
import com.gijun.fds.trafficbot.generation.EligibilityRule
import com.gijun.fds.trafficbot.kafka.SimulationEventPublisher
import com.gijun.fds.trafficbot.payment.FakePgClient
import com.gijun.fds.trafficbot.payment.FaultsStatus
import com.gijun.fds.trafficbot.payment.PaymentRequest
import com.gijun.fds.trafficbot.payment.PaymentResponse
import com.gijun.fds.trafficbot.persona.Persona
import com.gijun.fds.trafficbot.persona.PersonaParameters
import com.gijun.fds.trafficbot.run.RunSpec
import java.time.Instant
import java.util.UUID
import java.util.concurrent.CopyOnWriteArrayList

/** 테스트용 기본값. 사용자 수와 따라잡기 길이를 줄여 빠르게 돈다. */
object TrafficBotFixtures {
    val T0: Instant = Instant.parse("2026-10-19T00:00:00Z")

    val PERSONAS: Map<Persona, PersonaParameters> =
        mapOf(
            Persona.STUDENT to PersonaParameters(medianKrw = 8_000, sigma = 0.6, dailyRate = 1.0),
            Persona.OFFICE_WORKER to PersonaParameters(medianKrw = 25_000, sigma = 0.7, dailyRate = 0.7),
            Persona.HIGH_SPENDER to PersonaParameters(medianKrw = 150_000, sigma = 0.9, dailyRate = 0.5),
            Persona.SUBSCRIBER to
                PersonaParameters(
                    medianKrw = 13_900,
                    sigma = 0.0,
                    dailyRate = 0.214,
                    fixedAmountsKrw = listOf(4_900, 9_900, 13_900, 17_000, 29_000),
                ),
        )

    val MIX: Map<Persona, Int> =
        mapOf(Persona.STUDENT to 30, Persona.OFFICE_WORKER to 40, Persona.HIGH_SPENDER to 15, Persona.SUBSCRIBER to 15)

    val QUANTITIES: Map<Scenario, Int> =
        mapOf(Scenario.SPIKE_10X to 20, Scenario.DRIFT to 5, Scenario.COLD_LARGE to 5, Scenario.LEGIT_BIG_PURCHASE to 10)

    fun spec(
        t0: Instant = T0,
        seed: Long = 42,
        userCount: Int = 200,
        catchUpDays: Int = 30,
        catchUpTps: Int = 100_000,
        realtimeTps: Int = 0,
        quantities: Map<Scenario, Int> = QUANTITIES,
        stopAfterCatchUp: Boolean = true,
    ): RunSpec =
        RunSpec(
            seed = seed,
            t0 = t0,
            userCount = userCount,
            newUserPercent = 5,
            catchUpDays = catchUpDays,
            catchUpTps = catchUpTps,
            realtimeTps = realtimeTps,
            personaMix = MIX,
            personas = PERSONAS,
            scenarioQuantities = quantities,
            stopAfterCatchUp = stopAfterCatchUp,
        )

    fun settings(
        concurrency: Int = 4,
        defaults: RunSpec = spec(),
    ): TrafficBotSettings =
        TrafficBotSettings(
            port = 0,
            defaults =
                TrafficBotSettings.RunDefaults(
                    seed = defaults.seed,
                    userCount = defaults.userCount,
                    newUserPercent = defaults.newUserPercent,
                    catchUpDays = defaults.catchUpDays,
                    catchUpTps = defaults.catchUpTps,
                    realtimeTps = defaults.realtimeTps,
                    personaMix = defaults.personaMix,
                    personas = defaults.personas,
                    scenarioQuantities = defaults.scenarioQuantities,
                ),
            concurrency = concurrency,
            queueCapacity = 4,
            eligibility = ELIGIBILITY,
            stopDrainTimeoutMs = 5_000,
            fakePg = TrafficBotSettings.FakePgSettings(baseUrl = "http://fake-pg", connectTimeoutMs = 1_000, requestTimeoutMs = 1_000),
            retry = TrafficBotSettings.RetrySettings(maxAttempts = 3, initialBackoffMs = 1, maxBackoffMs = 5),
            kafka =
                TrafficBotSettings.KafkaSettings(
                    bootstrapServers = "unused:9092",
                    clientId = "traffic-bot-test",
                    maxBlockMs = 1_000,
                    requestTimeoutMs = 1_000,
                    deliveryTimeoutMs = 2_000,
                ),
        )

    val ELIGIBILITY = EligibilityRule(minSamples = 10, minSpanDays = 7, windowDays = 90)
}

/** 순서가 계약인 곳(명세 발행 → 첫 결제)을 확인하려고 결제와 발행을 한 줄 기록에 남긴다. */
class EventLog {
    val entries: MutableList<String> = CopyOnWriteArrayList()
}

/** 모든 결제를 승인하는 fake-pg. `approvedAt`은 `simulatedApprovedAt`(없으면 [realtimeNow])이다. */
class InMemoryFakePgClient(
    private val log: EventLog = EventLog(),
    private val faultsEnabled: Boolean = false,
    private val realtimeNow: Instant = TrafficBotFixtures.T0,
) : FakePgClient {
    data class Received(
        val idempotencyKey: UUID,
        val request: PaymentRequest,
        val txnId: TxnId,
    )

    val received: MutableList<Received> = CopyOnWriteArrayList()

    override suspend fun requestPayment(
        idempotencyKey: UUID,
        request: PaymentRequest,
    ): PaymentResponse {
        val txnId = TxnId("pg_$idempotencyKey")
        received += Received(idempotencyKey, request, txnId)
        log.entries += "payment:${request.userId}"
        return PaymentResponse.Approved(txnId, request.simulatedApprovedAt ?: realtimeNow)
    }

    override suspend fun getFaults(): FaultsStatus = FaultsStatus(anyEnabled = faultsEnabled)
}

class RecordingEventPublisher(
    private val log: EventLog = EventLog(),
) : SimulationEventPublisher {
    val runsStarted: MutableList<RunStartedV1> = CopyOnWriteArrayList()
    val groundTruths: MutableList<Pair<UserId, GroundTruthRecordedV1>> = CopyOnWriteArrayList()

    override suspend fun publishRunStarted(event: RunStartedV1) {
        runsStarted += event
        log.entries += "run-started:${event.runId}"
    }

    override suspend fun publishGroundTruthRecorded(
        userId: UserId,
        event: GroundTruthRecordedV1,
    ) {
        groundTruths += userId to event
        log.entries += "ground-truth:${event.txnId}"
    }
}
