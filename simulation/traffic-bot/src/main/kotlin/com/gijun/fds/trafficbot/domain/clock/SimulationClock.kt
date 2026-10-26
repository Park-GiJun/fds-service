package com.gijun.fds.trafficbot.domain.clock

import com.gijun.fds.contracts.vo.SimulationPhase
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.concurrent.atomic.AtomicReference

class SimulationClock private constructor(
    private val wallClock: Clock,
    val t0: Instant,
    val origin: Instant,
) {
    private val virtual = AtomicReference(origin)

    fun now(): Instant {
        val current = virtual.get()
        return if (phaseAt(current) == SimulationPhase.CATCH_UP) current else wallNow()
    }

    fun phaseAt(at: Instant): SimulationPhase = if (at < t0) SimulationPhase.CATCH_UP else SimulationPhase.REALTIME

    fun advanceTo(at: Instant) {
        require(at >= origin) { "가상 시각은 시작 시각보다 앞설 수 없다: $at < $origin" }
        require(at <= wallNow()) { "가상 시각은 벽시계를 앞지를 수 없다: $at" }
        virtual.accumulateAndGet(truncate(at)) { current, next -> maxOf(current, next) }
    }

    private fun wallNow(): Instant = truncate(wallClock.instant())

    companion object {
        fun start(
            wallClock: Clock,
            catchUpDays: Int,
        ): SimulationClock {
            require(catchUpDays >= 1) { "catchUpDays 는 1 이상이어야 한다: $catchUpDays" }
            val t0 = truncate(wallClock.instant())
            return SimulationClock(wallClock, t0, t0.minus(Duration.ofDays(catchUpDays.toLong())))
        }

        private fun truncate(at: Instant): Instant = at.truncatedTo(ChronoUnit.MICROS)
    }
}
