package com.gijun.fds.trafficbot.run

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.contracts.vo.SimulationPhase
import com.gijun.fds.trafficbot.EventLog
import com.gijun.fds.trafficbot.InMemoryFakePgClient
import com.gijun.fds.trafficbot.RecordingEventPublisher
import com.gijun.fds.trafficbot.TrafficBotFixtures
import com.gijun.fds.trafficbot.payment.FakePgClient
import com.gijun.fds.trafficbot.payment.KtorFakePgClient
import com.gijun.fds.trafficbot.persona.KrwAmounts
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.longs.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList
import kotlin.random.Random
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay

class RunRegistryTest :
    FunSpec({
        val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
        afterSpec { scope.cancel() }

        fun registry(
            client: FakePgClient,
            publisher: RecordingEventPublisher,
            wallNow: Instant = TrafficBotFixtures.T0,
            concurrency: Int = 4,
        ) = RunRegistry(
            settings = TrafficBotFixtures.settings(concurrency = concurrency),
            fakePg = client,
            publisher = publisher,
            wallClock = Clock.fixed(wallNow, ZoneOffset.UTC),
            scope = scope,
        )

        suspend fun RunRegistry.runToCompletion(command: StartRunCommand = StartRunCommand(stopAfterCatchUp = true)): Run {
            val run = startRun(command)
            eventually(30.seconds) { run.status shouldBe RunStatus.COMPLETED }
            return run
        }

        /** 실행 하나가 보낸 결제를 FDS 가 보는 값(사용자, 상대 시각, 금액, 시나리오)으로 줄 세운다. */
        fun fingerprint(
            run: Run,
            client: InMemoryFakePgClient,
            publisher: RecordingEventPublisher,
        ): List<String> {
            val scenarioByTxnId = publisher.groundTruths.associate { it.second.txnId to it.second.scenario }
            return client.received
                .map {
                    val offset = Duration.between(run.spec.catchUpStartAt, it.request.simulatedApprovedAt).toMillis()
                    "${it.request.userId}|$offset|${it.request.amount}|${scenarioByTxnId[it.txnId]}"
                }.sorted()
        }

        test("실행 명세를 fake-pg 장애 상태와 함께 첫 결제보다 먼저 발행한다") {
            val log = EventLog()
            val client = InMemoryFakePgClient(log, faultsEnabled = true)
            val publisher = RecordingEventPublisher(log)

            val run = registry(client, publisher).runToCompletion()

            log.entries.first() shouldBe "run-started:${run.runId}"
            log.entries.drop(1).none { it.startsWith("run-started") } shouldBe true
            val spec = publisher.runsStarted.single()
            spec.runId shouldBe run.runId
            spec.faultsEnabled shouldBe true
            spec.t0 shouldBe TrafficBotFixtures.T0
            spec.catchUpDays shouldBe 30
            spec.userCount shouldBe 200
            spec.scenarioQuantities shouldBe TrafficBotFixtures.QUANTITIES
            spec.personas.map { it.persona } shouldBe listOf("STUDENT", "OFFICE_WORKER", "HIGH_SPENDER", "SUBSCRIBER")
            spec.personas.sumOf { it.ratioPercent } shouldBe 100
        }

        test("모든 승인 거래에 정답을 하나씩 발행하고, 따라잡기 거래는 simulatedApprovedAt 을 싣는다") {
            val client = InMemoryFakePgClient()
            val publisher = RecordingEventPublisher()
            val run = registry(client, publisher).runToCompletion()

            val counters = run.counters.snapshot()
            counters.sent shouldBe client.received.size.toLong()
            counters.approved shouldBe counters.sent
            counters.groundTruthPublished shouldBe counters.sent
            publisher.groundTruths.size.toLong() shouldBe counters.sent
            publisher.groundTruths.all { it.second.runId == run.runId && it.second.phase == SimulationPhase.CATCH_UP } shouldBe true
            publisher.groundTruths.all { it.second.expectedAnomaly == it.second.scenario.isExpectedAnomaly } shouldBe true
            client.received.all { it.request.simulatedApprovedAt?.isBefore(TrafficBotFixtures.T0) == true } shouldBe true
            run.phase shouldBe SimulationPhase.REALTIME
        }

        test("같은 seed 면 동시성과 t0 가 달라도 따라잡기 거래열(상대 시각·금액·시나리오)이 같다") {
            val serialClient = InMemoryFakePgClient()
            val serialPublisher = RecordingEventPublisher()
            val serial = registry(serialClient, serialPublisher, concurrency = 1).runToCompletion()

            val parallelClient = InMemoryFakePgClient()
            val parallelPublisher = RecordingEventPublisher()
            val parallel =
                registry(parallelClient, parallelPublisher, wallNow = TrafficBotFixtures.T0.plus(Duration.ofDays(5)), concurrency = 8)
                    .runToCompletion()

            val expected = fingerprint(serial, serialClient, serialPublisher)
            expected.any { it.endsWith("|SPIKE_10X") } shouldBe true
            fingerprint(parallel, parallelClient, parallelPublisher) shouldBe expected
        }

        test("SPIKE 는 그 사용자가 승인 기록으로 자격을 갖춘 뒤에만, 최근 최대치의 8~15배로 넣는다") {
            val client = InMemoryFakePgClient()
            val publisher = RecordingEventPublisher()
            registry(client, publisher, concurrency = 8).runToCompletion()

            val scenarioByTxnId = publisher.groundTruths.associate { it.second.txnId to it.second.scenario }
            val spikes = client.received.filter { scenarioByTxnId[it.txnId] == Scenario.SPIKE_10X }
            spikes.shouldNotBeEmpty()
            client.received.groupBy { it.request.userId }.values.forEach { requests ->
                requests.forEachIndexed { index, current ->
                    if (scenarioByTxnId[current.txnId] != Scenario.SPIKE_10X) return@forEachIndexed
                    val at = requireNotNull(current.request.simulatedApprovedAt)
                    val baseline =
                        requests
                            .take(index)
                            .filter { !requireNotNull(scenarioByTxnId[it.txnId]).isExpectedAnomaly }
                            .filter { !requireNotNull(it.request.simulatedApprovedAt).isBefore(at.minus(Duration.ofDays(90))) }
                    (baseline.size >= 10) shouldBe true
                    Duration.between(baseline.first().request.simulatedApprovedAt, at) shouldBeGreaterThanOrEqualTo Duration.ofDays(7)
                    val max = baseline.maxOf { it.request.amount }
                    (current.request.amount in KrwAmounts.roundToHundred(max * 8.0)..KrwAmounts.roundToHundred(max * 15.0)) shouldBe true
                }
            }
        }

        test("COLD_LARGE 는 신규 사용자의 첫 5건 안에서 100만 원 이상이다") {
            val client = InMemoryFakePgClient()
            val publisher = RecordingEventPublisher()
            registry(client, publisher).runToCompletion()

            val scenarioByTxnId = publisher.groundTruths.associate { it.second.txnId to it.second.scenario }
            val byUser = client.received.groupBy { it.request.userId }
            val coldUsers = byUser.filterValues { requests -> requests.any { scenarioByTxnId[it.txnId] == Scenario.COLD_LARGE } }
            coldUsers.size shouldBe TrafficBotFixtures.QUANTITIES.getValue(Scenario.COLD_LARGE)
            coldUsers.values.forEach { requests ->
                val index = requests.indexOfFirst { scenarioByTxnId[it.txnId] == Scenario.COLD_LARGE }
                (index < 5) shouldBe true
                requests[index].request.amount shouldBeGreaterThanOrEqual 1_000_000
            }
        }

        test("같은 사용자의 다음 결제는 앞 결제 응답을 받은 뒤에 보낸다") {
            val inFlightUsers = ConcurrentHashMap.newKeySet<String>()
            val overlaps = CopyOnWriteArrayList<String>()
            val maxConcurrent =
                java.util.concurrent.atomic
                    .AtomicInteger()
            val current =
                java.util.concurrent.atomic
                    .AtomicInteger()
            val engine =
                MockEngine { request ->
                    if (request.url.encodedPath == "/api/fakepg/faults") {
                        return@MockEngine respond(
                            """{"anyEnabled":false}""",
                            HttpStatusCode.OK,
                            headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    }
                    val body = ContractJson.mapper.readTree((request.body as TextContent).text)
                    val userId = body.get("userId").asString()
                    if (!inFlightUsers.add(userId)) overlaps += userId
                    maxConcurrent.accumulateAndGet(current.incrementAndGet(), ::maxOf)
                    try {
                        delay(Random.nextLong(0, 4))
                        respond(
                            """{"txnId":"pg_${request.headers["Idempotency-Key"]}","status":"APPROVED","approvedAt":"${body.get(
                                "simulatedApprovedAt",
                            ).asString()}"}""",
                            HttpStatusCode.OK,
                            headersOf(HttpHeaders.ContentType, "application/json"),
                        )
                    } finally {
                        current.decrementAndGet()
                        inFlightUsers.remove(userId)
                    }
                }
            val publisher = RecordingEventPublisher()
            val client = KtorFakePgClient(engine, TrafficBotFixtures.settings().fakePg)
            val run =
                registry(client, publisher, concurrency = 8).runToCompletion(
                    StartRunCommand(
                        userCount = 30,
                        catchUpDays = 10,
                        scenarioQuantities = Scenario.entries.filter { it != Scenario.NORMAL }.associateWith { 0 },
                        stopAfterCatchUp = true,
                    ),
                )

            run.counters.snapshot().approved shouldBeGreaterThanOrEqual 50
            overlaps.shouldBeEmpty()
            (maxConcurrent.get() > 1) shouldBe true // 사용자 사이에는 동시에 보낸다
            publisher.groundTruths.all {
                it.second.txnId.value
                    .startsWith("pg_")
            } shouldBe true
        }
    })

private infix fun Duration.shouldBeGreaterThanOrEqualTo(other: Duration) {
    (this >= other) shouldBe true
}
