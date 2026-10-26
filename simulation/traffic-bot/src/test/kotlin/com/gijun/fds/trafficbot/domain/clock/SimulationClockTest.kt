package com.gijun.fds.trafficbot.domain.clock

import com.gijun.fds.contracts.vo.SimulationPhase
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset

class SimulationClockTest :
    FunSpec({
        val wall = Instant.parse("2026-10-26T00:00:00.123456789Z")
        val truncated = Instant.parse("2026-10-26T00:00:00.123456Z")
        val wallClock = Clock.fixed(wall, ZoneOffset.UTC)

        test("시작하면 T0 는 마이크로초로 자른 벽시계이고 가상 시각은 T0 - 따라잡기 일수에서 출발한다") {
            val clock = SimulationClock.start(wallClock, 90)

            clock.t0 shouldBe truncated
            clock.origin shouldBe truncated.minus(Duration.ofDays(90))
            clock.now() shouldBe clock.origin
            clock.phaseAt(clock.now()) shouldBe SimulationPhase.CATCH_UP
        }

        test("advanceTo 로 가상 시각이 앞으로 가고 마이크로초로 잘린다") {
            val clock = SimulationClock.start(wallClock, 90)
            val target = clock.origin.plus(Duration.ofDays(1)).plusNanos(999)

            clock.advanceTo(target)

            clock.now() shouldBe clock.origin.plus(Duration.ofDays(1))
        }

        test("과거 시각을 넣어도 가상 시각은 뒤로 가지 않는다") {
            val clock = SimulationClock.start(wallClock, 90)
            val later = clock.origin.plus(Duration.ofDays(2))
            clock.advanceTo(later)

            clock.advanceTo(clock.origin.plus(Duration.ofDays(1)))

            clock.now() shouldBe later
        }

        test("벽시계를 앞지르는 시각은 거부한다") {
            val clock = SimulationClock.start(wallClock, 90)

            shouldThrow<IllegalArgumentException> { clock.advanceTo(truncated.plusNanos(1_000)) }
        }

        test("시작 시각보다 앞선 시각은 거부한다") {
            val clock = SimulationClock.start(wallClock, 90)

            shouldThrow<IllegalArgumentException> { clock.advanceTo(clock.origin.minusNanos(1_000)) }
        }

        test("T0 에 닿으면 REALTIME 이고 now 는 벽시계다") {
            val clock = SimulationClock.start(wallClock, 90)

            clock.advanceTo(clock.t0)

            clock.phaseAt(clock.t0) shouldBe SimulationPhase.REALTIME
            clock.now() shouldBe truncated
        }

        test("따라잡기 일수가 1 보다 작으면 거부한다") {
            shouldThrow<IllegalArgumentException> { SimulationClock.start(wallClock, 0) }
        }
    })
