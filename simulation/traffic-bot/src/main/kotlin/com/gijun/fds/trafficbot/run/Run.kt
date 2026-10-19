package com.gijun.fds.trafficbot.run

import com.gijun.fds.contracts.message.RunStartedV1
import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.contracts.vo.SimulationPhase
import com.gijun.fds.trafficbot.clock.SimulationClock
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.channels.Channel

/**
 * 봇 실행 1회의 상태 (SIM001 §5). 메모리에만 둔다.
 *
 * @property startedEvent 발행한 실행 명세. 제어 API 가 그대로 보여 준다
 * @property injectionCandidates 즉석 주입 시나리오별 대상 인원. 0 이면 그 시나리오는 주입할 수 없다
 */
class Run(
    val runId: String,
    val spec: RunSpec,
    val startedEvent: RunStartedV1,
    val injectionCandidates: Map<Scenario, Int>,
    private val clock: SimulationClock,
) {
    val counters = RunCounters()
    private val statusRef = AtomicReference(RunStatus.RUNNING)
    private val stopRequested = AtomicBoolean(false)

    /** 실시간 구간 rate. 제어 API 가 바꾸고 발행 루프가 매번 읽는다. 0 이면 쉰다. */
    @Volatile
    var realtimeTps: Int = spec.realtimeTps

    /** 즉석 주입 요청. 발행 루프가 실시간 거래 사이사이에 꺼낸다 (같은 사용자 순서를 지키려고 같은 경로로 보낸다). */
    val injections: Channel<InjectionRequest> = Channel(Channel.UNLIMITED)

    val status: RunStatus get() = statusRef.get()
    val phase: SimulationPhase get() = clock.phase
    val isStopRequested: Boolean get() = stopRequested.get()

    fun requestStop() {
        stopRequested.set(true)
    }

    /** `RUNNING`에서 한 번만 끝 상태로 바뀐다. */
    fun finish(status: RunStatus) {
        require(status != RunStatus.RUNNING) { "끝 상태가 아니다: $status" }
        statusRef.compareAndSet(RunStatus.RUNNING, status)
    }
}

data class InjectionRequest(
    val scenario: Scenario,
    val count: Int,
)
