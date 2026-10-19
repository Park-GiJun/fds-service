package com.gijun.fds.trafficbot.run

import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.contracts.vo.SimulationPhase
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.trafficbot.InMemoryFakePgClient
import com.gijun.fds.trafficbot.RecordingEventPublisher
import com.gijun.fds.trafficbot.TrafficBotFixtures
import com.gijun.fds.trafficbot.generation.ApprovedHistories
import com.gijun.fds.trafficbot.generation.PaymentDraft
import com.gijun.fds.trafficbot.generation.UserRoster
import com.gijun.fds.trafficbot.payment.FakePgClient
import com.gijun.fds.trafficbot.payment.FaultsStatus
import com.gijun.fds.trafficbot.payment.KtorFakePgClient
import com.gijun.fds.trafficbot.payment.PaymentRequest
import com.gijun.fds.trafficbot.payment.PaymentResponse
import com.gijun.fds.trafficbot.payment.PaymentSender
import com.gijun.fds.trafficbot.scenario.SpikeInjection
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.time.Duration
import java.time.Instant
import java.util.UUID

class PaymentWorkflowTest :
    FunSpec({
        val runId = "0199f000-0000-7000-8000-000000000001"
        val start = Instant.parse("2026-07-01T00:00:00Z")
        val json = headersOf(HttpHeaders.ContentType, "application/json")

        fun draft(
            ordinal: Long,
            eventAt: Instant = start.plus(Duration.ofDays(ordinal)),
            amount: Long = 10_000 + ordinal * 100,
            scenario: Scenario = Scenario.NORMAL,
            armedSpikes: List<SpikeInjection> = emptyList(),
        ) = PaymentDraft(
            userIndex = 0,
            userId = UserRoster.userIdOf(0),
            ordinal = ordinal,
            eventAt = eventAt,
            phase = SimulationPhase.CATCH_UP,
            amount = amount,
            scenario = scenario,
            armedSpikes = armedSpikes,
            merchantId = "m_0001",
            mcc = "5814",
            channel = "OFFLINE",
            country = "KR",
            cardMasked = "****-****-****-0001",
            idempotencyKey = UUID.nameUUIDFromBytes("k$ordinal".toByteArray()),
        )

        fun workflow(
            client: FakePgClient,
            publisher: RecordingEventPublisher,
            counters: RunCounters = RunCounters(),
        ) = PaymentWorkflow(
            runId = runId,
            sender = PaymentSender(client, TrafficBotFixtures.settings().retry),
            publisher = publisher,
            histories = ApprovedHistories(1, TrafficBotFixtures.ELIGIBILITY),
            counters = counters,
        )

        test("SPIKE 는 자격(n ≥ 10, spanDays ≥ 7)을 갖춘 첫 거래에 최근 최대치 × 배수로 넣는다") {
            val client = InMemoryFakePgClient()
            val publisher = RecordingEventPublisher()
            val flow = workflow(client, publisher)
            val spike = SpikeInjection(plannedAt = start, multiplier = 10.0)

            // 계획 시각은 첫 거래 때 이미 지났지만, 자격 전에는 넣지 않고 기다린다.
            flow.submit(draft(0, armedSpikes = listOf(spike)))
            (1L..11L).forEach { flow.submit(draft(it)) }

            val scenarios = publisher.groundTruths.map { it.second.scenario }
            scenarios.indexOf(Scenario.SPIKE_10X) shouldBe 10 // 앞선 10건(0~9일)이 쌓인 10일째
            scenarios.count { it == Scenario.SPIKE_10X } shouldBe 1
            val spikeRequest = client.received[10].request
            spikeRequest.amount shouldBe (10_000L + 9 * 100) * 10
            publisher.groundTruths[10].second.expectedAnomaly shouldBe true
            // SPIKE 는 봇 기록에서도 빠진다: 다음 거래가 NORMAL 로 나간다
            scenarios[11] shouldBe Scenario.NORMAL
        }

        test("기록이 하루에 몰려 spanDays 가 7 보다 작으면 SPIKE 를 넣지 않는다") {
            val client = InMemoryFakePgClient()
            val publisher = RecordingEventPublisher()
            val flow = workflow(client, publisher)

            (0L..14L).forEach {
                flow.submit(
                    draft(
                        it,
                        eventAt = start.plusSeconds(it * 60),
                        armedSpikes = if (it == 0L) listOf(SpikeInjection(start, 9.0)) else emptyList(),
                    ),
                )
            }
            publisher.groundTruths.none { it.second.scenario == Scenario.SPIKE_10X } shouldBe true
        }

        test("200 이면 정답을 runId·phase·시나리오와 함께 발행하고, 402 면 정답이 없다") {
            val responses = ArrayDeque(listOf(HttpStatusCode.OK, HttpStatusCode.PaymentRequired))
            val engine =
                MockEngine {
                    when (responses.removeFirst()) {
                        HttpStatusCode.OK -> {
                            respond(
                                """{"txnId":"pg_A","status":"APPROVED","approvedAt":"$start"}""",
                                HttpStatusCode.OK,
                                json,
                            )
                        }

                        else -> {
                            respond("""{"code":"PAYMENT_DECLINED"}""", HttpStatusCode.PaymentRequired, json)
                        }
                    }
                }
            val publisher = RecordingEventPublisher()
            val counters = RunCounters()
            val flow = workflow(KtorFakePgClient(engine, TrafficBotFixtures.settings().fakePg), publisher, counters)

            flow.submit(draft(0, scenario = Scenario.LEGIT_BIG_PURCHASE, amount = 1_000_000))
            flow.submit(draft(1))

            publisher.groundTruths shouldHaveSize 1
            val (userId, groundTruth) = publisher.groundTruths.single()
            userId shouldBe UserRoster.userIdOf(0)
            groundTruth.runId shouldBe runId
            groundTruth.phase shouldBe SimulationPhase.CATCH_UP
            groundTruth.txnId shouldBe TxnId("pg_A")
            groundTruth.scenario shouldBe Scenario.LEGIT_BIG_PURCHASE
            groundTruth.expectedAnomaly shouldBe false
            counters.snapshot().let {
                it.sent shouldBe 2
                it.approved shouldBe 1
                it.declined shouldBe 1
                it.groundTruthPublished shouldBe 1
            }
        }

        test("503 뒤 200 이면 같은 Idempotency-Key 로 재시도하고 정답은 한 번만 발행한다") {
            val keys = mutableListOf<String?>()
            var calls = 0
            val engine =
                MockEngine { request ->
                    keys += request.headers["Idempotency-Key"]
                    if (calls++ == 0) {
                        respond("""{"code":"EVENT_PUBLISH_FAILED"}""", HttpStatusCode.ServiceUnavailable, json)
                    } else {
                        respond("""{"txnId":"pg_B","status":"APPROVED","approvedAt":"$start"}""", HttpStatusCode.OK, json)
                    }
                }
            val publisher = RecordingEventPublisher()
            val flow = workflow(KtorFakePgClient(engine, TrafficBotFixtures.settings().fakePg), publisher)
            val draft = draft(0)

            flow.submit(draft)

            keys shouldBe listOf(draft.idempotencyKey.toString(), draft.idempotencyKey.toString())
            publisher.groundTruths.map { it.second.txnId } shouldBe listOf(TxnId("pg_B"))
        }

        test("재시도를 포기한 결제는 실패로 세고 정답이 없다") {
            val client =
                object : FakePgClient {
                    override suspend fun requestPayment(
                        idempotencyKey: UUID,
                        request: PaymentRequest,
                    ): PaymentResponse = PaymentResponse.Unavailable("timeout")

                    override suspend fun getFaults(): FaultsStatus = FaultsStatus(false)
                }
            val publisher = RecordingEventPublisher()
            val counters = RunCounters()
            workflow(client, publisher, counters).submit(draft(0))

            publisher.groundTruths.shouldBeEmpty()
            counters.snapshot().failed shouldBe 1
        }
    })
