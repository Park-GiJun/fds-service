package com.gijun.fds.trafficbot.clock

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
        val wallNow = Instant.parse("2026-10-19T00:00:00Z")
        val wall = Clock.fixed(wallNow, ZoneOffset.UTC)
        val start = wallNow.minus(Duration.ofDays(90))

        test("따라잡기 구간에서는 다음 거래 시각으로 바로 넘어간다") {
            val clock = SimulationClock(wall, start)
            clock.phase shouldBe SimulationPhase.CATCH_UP
            clock.now() shouldBe start

            val eventAt = start.plus(Duration.ofDays(30))
            clock.advanceTo(eventAt) shouldBe true
            clock.now() shouldBe eventAt
            clock.phase shouldBe SimulationPhase.CATCH_UP
        }

        test("다음 거래 시각이 벽시계에 닿으면 REALTIME 으로 바뀌고 벽시계를 앞지르지 않는다") {
            val clock = SimulationClock(wall, start)

            clock.advanceTo(wallNow.plusSeconds(1)) shouldBe false
            clock.phase shouldBe SimulationPhase.REALTIME
            clock.now() shouldBe wallNow

            // 한 번 바뀌면 과거 시각도 따라잡기 거래로 받지 않는다
            clock.advanceTo(start.plusSeconds(1)) shouldBe false
            clock.phase shouldBe SimulationPhase.REALTIME
        }

        test("벽시계와 같은 시각도 따라잡기 거래로 받지 않는다") {
            val clock = SimulationClock(wall, start)
            clock.advanceTo(wallNow) shouldBe false
            clock.phase shouldBe SimulationPhase.REALTIME
        }

        test("가상 시계는 뒤로 가지 않는다") {
            val clock = SimulationClock(wall, start)
            clock.advanceTo(start.plusSeconds(10))
            shouldThrow<IllegalArgumentException> { clock.advanceTo(start.plusSeconds(5)) }
        }

        test("시작 시각이 벽시계보다 미래면 벽시계에서 출발한다") {
            val clock = SimulationClock(wall, wallNow.plusSeconds(60))
            clock.now() shouldBe wallNow
        }
    })
