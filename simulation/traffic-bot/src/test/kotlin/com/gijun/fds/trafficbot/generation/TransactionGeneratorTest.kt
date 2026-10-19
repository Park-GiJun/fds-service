package com.gijun.fds.trafficbot.generation

import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.contracts.vo.SimulationPhase
import com.gijun.fds.trafficbot.TrafficBotFixtures
import com.gijun.fds.trafficbot.clock.SimulationClock
import com.gijun.fds.trafficbot.id.IdempotencyKeyGenerator
import com.gijun.fds.trafficbot.run.RunSpec
import com.gijun.fds.trafficbot.scenario.ScenarioPlan
import com.gijun.fds.trafficbot.scenario.ScenarioPlanner
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeSortedWith
import io.kotest.matchers.collections.shouldNotBeEmpty
import io.kotest.matchers.longs.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

class TransactionGeneratorTest :
    FunSpec({
        val runId = "0199f000-0000-7000-8000-000000000001"

        class Generated(
            val spec: RunSpec,
            val roster: UserRoster,
            val plan: ScenarioPlan,
            val clock: SimulationClock,
            val generator: TransactionGenerator,
            val drafts: List<PaymentDraft>,
        )

        fun generate(
            spec: RunSpec,
            wallNow: Instant = spec.t0,
        ): Generated {
            val random = SeedStreams.plan(spec.seed)
            val roster = UserRoster.create(spec, random)
            val plan = ScenarioPlanner.plan(spec, roster, random)
            val clock = SimulationClock(Clock.fixed(wallNow, ZoneOffset.UTC), spec.catchUpStartAt)
            val generator = TransactionGenerator(spec, roster, plan, IdempotencyKeyGenerator(spec.seed, runId))
            val drafts = generateSequence { generator.nextCatchUp(clock) }.toList()
            return Generated(spec, roster, plan, clock, generator, drafts)
        }

        /** FDS 가 보는 값만 상대 시각으로 비교한다. */
        fun Generated.fingerprint(): List<String> =
            drafts.map {
                val offsetMillis = Duration.between(spec.catchUpStartAt, it.eventAt).toMillis()
                "${it.userId}|$offsetMillis|${it.amount}|${it.scenario}|${it.armedSpikes.size}|${it.merchantId}|${it.mcc}|${it.channel}"
            }

        test("같은 seed 면 따라잡기 거래열이 같다") {
            val spec = TrafficBotFixtures.spec()
            val first = generate(spec)
            val second = generate(spec)

            first.drafts.shouldNotBeEmpty()
            second.fingerprint() shouldBe first.fingerprint()
            second.drafts.map { it.idempotencyKey } shouldBe first.drafts.map { it.idempotencyKey }
        }

        test("t0 가 달라도 상대 시각·금액·시나리오가 같다") {
            val first = generate(TrafficBotFixtures.spec())
            val shifted = generate(TrafficBotFixtures.spec(t0 = TrafficBotFixtures.T0.plus(Duration.ofDays(17)).plusMillis(123)))

            shifted.fingerprint() shouldBe first.fingerprint()
        }

        test("seed 가 다르면 거래열이 다르다") {
            generate(TrafficBotFixtures.spec(seed = 7)).fingerprint() shouldNotBe generate(TrafficBotFixtures.spec(seed = 8)).fingerprint()
        }

        test("따라잡기 거래는 시각순이고 벽시계를 넘지 않으며, 끝나면 REALTIME 으로 바뀐다") {
            val generated = generate(TrafficBotFixtures.spec())

            generated.drafts.map { it.eventAt } shouldBeSortedWith naturalOrder()
            generated.drafts.all { it.eventAt.isBefore(generated.spec.t0) && it.phase == SimulationPhase.CATCH_UP } shouldBe true
            generated.drafts
                .first()
                .eventAt
                .isBefore(generated.spec.catchUpStartAt) shouldBe false
            generated.clock.phase shouldBe SimulationPhase.REALTIME
            generated.generator.nextCatchUp(generated.clock) shouldBe null
        }

        test("금액은 100원 단위이고 100원 이상이다") {
            generate(TrafficBotFixtures.spec()).drafts.forEach {
                it.amount % 100 shouldBe 0
                it.amount shouldBeGreaterThanOrEqual 100
            }
        }

        test("거래량은 페르소나 하루 빈도에 맞는다") {
            val spec = TrafficBotFixtures.spec(userCount = 1_000, catchUpDays = 60, quantities = emptyMap())
            val generated = generate(spec)
            val expected =
                (0 until generated.roster.size).sumOf { index ->
                    val activeDays =
                        Duration.between(Instant.ofEpochMilli(generated.roster.joinedAtMillisOf(index)), spec.t0).toMillis() / 86_400_000.0
                    spec.personas.getValue(generated.roster.personaOf(index)).dailyRate * activeDays
                }
            val ratio = generated.drafts.size / expected
            (ratio in 0.95..1.05) shouldBe true
        }

        test("신규 가입 사용자는 가입 뒤에만 결제하고, COLD_LARGE 는 첫 5건 안에서 100만 원 이상이다") {
            val generated = generate(TrafficBotFixtures.spec())
            val byUser = generated.drafts.groupBy { it.userIndex }

            generated.drafts.all { !it.eventAt.isBefore(Instant.ofEpochMilli(generated.roster.joinedAtMillisOf(it.userIndex))) } shouldBe
                true
            generated.plan.coldLargesByUser.forEach { (userIndex, injection) ->
                val drafts = byUser.getValue(userIndex)
                val cold = drafts.filter { it.scenario == Scenario.COLD_LARGE }
                cold.size shouldBe 1
                (cold.single().ordinal < 5) shouldBe true
                cold.single().amount shouldBe injection.amount
                cold.single().amount shouldBeGreaterThanOrEqual 1_000_000
            }
            generated.drafts.filter { it.scenario == Scenario.COLD_LARGE }.size shouldBe generated.plan.coldLargesByUser.size
        }

        test("DRIFT 거래는 전용 집단의 4주 기간 안에만 있다") {
            val generated = generate(TrafficBotFixtures.spec())
            val drifts = generated.drafts.filter { it.scenario == Scenario.DRIFT }

            drifts.shouldNotBeEmpty()
            drifts.all {
                generated.plan.driftsByUser
                    .getValue(it.userIndex)
                    .isInWindow(it.eventAt)
            } shouldBe true
        }

        test("LEGIT_BIG_PURCHASE 는 계획 수량만큼 100만 원 전후로 나온다") {
            val generated = generate(TrafficBotFixtures.spec())
            val legit = generated.drafts.filter { it.scenario == Scenario.LEGIT_BIG_PURCHASE }

            legit.size shouldBe generated.plan.legitPurchaseCount
            legit.all { it.amount in 900_000..1_100_000 } shouldBe true
        }

        test("계획된 SPIKE 는 계획 시각에 그 사용자의 거래 1건으로 하나씩 실린다") {
            val generated = generate(TrafficBotFixtures.spec())
            val armed = generated.drafts.filter { it.armedSpikes.isNotEmpty() }

            armed.size shouldBe generated.plan.spikeCount
            armed.all { draft -> draft.armedSpikes.single().plannedAt == draft.eventAt } shouldBe true
            armed.all { it.userIndex in generated.plan.spikesByUser } shouldBe true
        }
    })
