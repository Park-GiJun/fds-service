package com.gijun.fds.trafficbot.scenario

import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.trafficbot.TrafficBotFixtures
import com.gijun.fds.trafficbot.generation.SeedStreams
import com.gijun.fds.trafficbot.generation.UserRoster
import com.gijun.fds.trafficbot.persona.Persona
import com.gijun.fds.trafficbot.run.RunSpec
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.longs.shouldBeGreaterThanOrEqual
import io.kotest.matchers.ranges.shouldBeIn
import io.kotest.matchers.shouldBe
import java.time.Duration
import kotlin.math.pow

class ScenarioPlannerTest :
    FunSpec({
        fun planOf(spec: RunSpec): Pair<UserRoster, ScenarioPlan> {
            val random = SeedStreams.plan(spec.seed)
            val roster = UserRoster.create(spec, random)
            return roster to ScenarioPlanner.plan(spec, roster, random)
        }

        test("시나리오 수량대로 계획한다") {
            val spec =
                TrafficBotFixtures.spec(
                    userCount = 10_000,
                    catchUpDays = 90,
                    quantities =
                        mapOf(
                            Scenario.SPIKE_10X to 300,
                            Scenario.DRIFT to 100,
                            Scenario.COLD_LARGE to 100,
                            Scenario.LEGIT_BIG_PURCHASE to 200,
                        ),
                )
            val (roster, plan) = planOf(spec)

            plan.spikeCount shouldBe 300
            plan.driftsByUser.size shouldBe 100
            plan.coldLargesByUser.size shouldBe 100
            plan.legitPurchaseCount shouldBe 200

            plan.spikesByUser.keys.all {
                roster.personaOf(it) in setOf(Persona.STUDENT, Persona.OFFICE_WORKER) && !roster.isNewUser(it) && it !in plan.driftsByUser
            } shouldBe true
            plan.driftsByUser.keys.all { roster.personaOf(it) == Persona.OFFICE_WORKER && !roster.isNewUser(it) } shouldBe true
            plan.coldLargesByUser.keys.all(roster::isNewUser) shouldBe true
            plan.legitPurchasesByUser.keys.all { roster.personaOf(it) == Persona.HIGH_SPENDER } shouldBe true
        }

        test("주입 값은 시나리오 규칙 범위 안이다") {
            val spec = TrafficBotFixtures.spec(userCount = 2_000, catchUpDays = 90)
            val (roster, plan) = planOf(spec)
            val catchUpEnd = spec.t0

            plan.spikesByUser.values.flatten().forEach {
                (it.multiplier >= 8.0 && it.multiplier < 15.0) shouldBe true
                it.plannedAt.isBefore(catchUpEnd) shouldBe true
            }
            plan.coldLargesByUser.forEach { (userIndex, cold) ->
                val joinedAt = roster.joinedAtMillisOf(userIndex)
                (cold.plannedAt.toEpochMilli() - joinedAt) shouldBeIn 0L..Duration.ofDays(3).toMillis()
                cold.plannedAt.isBefore(catchUpEnd) shouldBe true
                cold.amount shouldBeGreaterThanOrEqual 1_000_000
            }
            plan.legitPurchasesByUser.values
                .flatten()
                .forEach { (it.amount in 900_000..1_100_000) shouldBe true }
            // DRIFT 4주는 따라잡기 안에서 끝난다
            plan.driftsByUser.values.all { !it.endAt.isAfter(catchUpEnd) && !it.startAt.isBefore(spec.catchUpStartAt) } shouldBe true
        }

        test("DRIFT 는 주마다 10% 씩 오르고 기간 뒤에는 마지막 주 수준에 머문다") {
            val window = DriftWindow(TrafficBotFixtures.T0)
            window.multiplierAt(TrafficBotFixtures.T0.minusSeconds(1)) shouldBe 1.0
            window.multiplierAt(TrafficBotFixtures.T0) shouldBe 1.1
            window.multiplierAt(TrafficBotFixtures.T0.plus(Duration.ofDays(21))) shouldBe (1.1.pow(4) plusOrMinus 1e-12)
            window.isInWindow(TrafficBotFixtures.T0.plus(Duration.ofDays(28))) shouldBe false
            window.multiplierAt(TrafficBotFixtures.T0.plus(Duration.ofDays(60))) shouldBe (1.1.pow(4) plusOrMinus 1e-12)
        }

        test("같은 seed 면 같은 계획이 나온다") {
            val spec = TrafficBotFixtures.spec()
            val shiftedSpec = spec.copy(t0 = spec.t0.plus(Duration.ofDays(3)))
            val first = planOf(spec).second
            val second = planOf(shiftedSpec).second

            second.spikesByUser.mapValues { (_, spikes) -> spikes.map { it.multiplier } } shouldBe
                first.spikesByUser.mapValues { (_, spikes) -> spikes.map { it.multiplier } }
            // 시각은 t0 만큼 평행 이동한다 (SIM001 §2.3)
            second.coldLargesByUser.mapValues { (_, cold) ->
                cold.amount to Duration.between(shiftedSpec.catchUpStartAt, cold.plannedAt)
            } shouldBe
                first.coldLargesByUser.mapValues { (_, cold) -> cold.amount to Duration.between(spec.catchUpStartAt, cold.plannedAt) }
            second.driftsByUser.keys shouldBe first.driftsByUser.keys
        }

        test("대상 집단이 수량보다 작으면 계획을 거부한다") {
            shouldThrow<IllegalArgumentException> {
                planOf(TrafficBotFixtures.spec(userCount = 100, quantities = mapOf(Scenario.COLD_LARGE to 50)))
            }
        }

        test("따라잡기가 4주보다 짧으면 DRIFT 를 계획하지 않는다") {
            shouldThrow<IllegalArgumentException> {
                planOf(TrafficBotFixtures.spec(catchUpDays = 20, quantities = mapOf(Scenario.DRIFT to 1)))
            }
        }
    })
