package com.gijun.fds.trafficbot.run

import kotlin.time.Duration.Companion.nanoseconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import kotlinx.coroutines.delay

/**
 * 발행 처리량 상한 (SIM001 §2.2 `catch-up-tps`, §5.1 실시간 rate). 초안을 내보내는 루프 하나만 쓴다.
 *
 * 시작 시점부터 `n / tps`초에 n 번째 허가를 낸다. 결제가 느려 밀렸다가 한꺼번에 몰아 보내지 않도록
 * 1초 넘게 뒤처지면 기준점을 다시 잡는다.
 */
class ThroughputPacer(
    private val timeSource: TimeSource = TimeSource.Monotonic,
) {
    private var tps = 0
    private var windowStart: TimeMark = timeSource.markNow()
    private var permits = 0L

    suspend fun awaitPermit(currentTps: Int) {
        require(currentTps > 0) { "tps 는 0 보다 커야 한다: $currentTps" }
        if (currentTps != tps) reset(currentTps)
        val dueNanos = permits * NANOS_PER_SECOND / tps
        val elapsedNanos = windowStart.elapsedNow().inWholeNanoseconds
        when {
            dueNanos > elapsedNanos -> delay((dueNanos - elapsedNanos).nanoseconds)
            elapsedNanos - dueNanos > MAX_LAG_NANOS -> reset(currentTps)
        }
        permits++
    }

    private fun reset(currentTps: Int) {
        tps = currentTps
        windowStart = timeSource.markNow()
        permits = 0
    }

    private companion object {
        const val NANOS_PER_SECOND = 1_000_000_000L
        const val MAX_LAG_NANOS = NANOS_PER_SECOND
    }
}
