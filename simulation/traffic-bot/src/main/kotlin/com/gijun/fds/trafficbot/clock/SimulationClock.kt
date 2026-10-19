package com.gijun.fds.trafficbot.clock

import com.gijun.fds.contracts.vo.SimulationPhase
import java.time.Clock
import java.time.Instant

/**
 * 봇이 거래 시각을 정하는 가상 시계 (SIM001 §2.2).
 *
 * - `CATCH_UP`: `T0 − catchUpDays`에서 출발해 다음 거래 시각으로 **기다리지 않고** 넘어간다.
 * - 다음 거래 시각이 벽시계에 닿으면 `REALTIME`으로 바뀌고, 그 뒤로는 벽시계와 같다. 한 번 바뀌면 되돌아가지 않는다.
 * - **벽시계를 앞지르지 않는다.** 미래의 `approvedAt`을 만들지 않는다.
 *
 * 한 실행의 발행 루프 하나만 시계를 진행한다. 읽기([phase], [now])는 제어 API 가 다른 스레드에서 한다.
 */
class SimulationClock(
    private val wallClock: Clock,
    startAt: Instant,
) {
    @Volatile
    var phase: SimulationPhase = SimulationPhase.CATCH_UP
        private set

    @Volatile
    private var virtualNow: Instant = minOf(startAt, wallClock.instant())

    /** 현재 가상 시각. `REALTIME`이면 벽시계다. */
    fun now(): Instant = if (phase == SimulationPhase.REALTIME) wallClock.instant() else virtualNow

    /**
     * 따라잡기 구간에서 다음 거래 시각 [eventAt]으로 넘어간다.
     *
     * @return 그 시각이 아직 과거라 따라잡기 거래로 보내도 되면 `true`. 벽시계에 닿았으면 `REALTIME`으로 바꾸고 `false`
     */
    fun advanceTo(eventAt: Instant): Boolean {
        if (phase == SimulationPhase.REALTIME) return false
        require(!eventAt.isBefore(virtualNow)) { "가상 시계는 뒤로 가지 않는다: now=$virtualNow eventAt=$eventAt" }
        val wallNow = wallClock.instant()
        if (!eventAt.isBefore(wallNow)) {
            virtualNow = wallNow
            phase = SimulationPhase.REALTIME
            return false
        }
        virtualNow = eventAt
        return true
    }
}
