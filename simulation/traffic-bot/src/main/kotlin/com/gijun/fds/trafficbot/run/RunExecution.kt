package com.gijun.fds.trafficbot.run

import com.gijun.fds.trafficbot.clock.SimulationClock
import com.gijun.fds.trafficbot.generation.PaymentDraft
import com.gijun.fds.trafficbot.generation.TransactionGenerator
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.delay

private val log = KotlinLogging.logger {}

/**
 * 실행 1회의 발행 루프 (SIM001 §2.2). 따라잡기 → (설정에 따라) 실시간.
 *
 * 초안 생성과 가상 시계 진행은 이 루프 하나에서만 한다. 그래야 생성 순서가 결제 응답 순서와 무관해진다 (§2.3).
 */
class RunExecution(
    private val run: Run,
    private val clock: SimulationClock,
    private val generator: TransactionGenerator,
    private val workflow: PaymentWorkflow,
    private val dispatcher: PaymentDispatcher,
    private val pacer: ThroughputPacer = ThroughputPacer(),
) {
    /** 정지 요청이나 따라잡기 완료(`stopAfterCatchUp`)까지 돈다. 보낸 결제가 모두 끝난 뒤에 돌아온다. */
    suspend fun execute(): RunStatus {
        dispatcher.dispatchAll(workflow) { dispatch ->
            catchUp(dispatch)
            if (!run.isStopRequested && !run.spec.stopAfterCatchUp) realtime(dispatch)
        }
        return if (run.isStopRequested) RunStatus.STOPPED else RunStatus.COMPLETED
    }

    private suspend fun catchUp(dispatch: suspend (PaymentDraft) -> Unit) {
        while (!run.isStopRequested) {
            val draft = generator.nextCatchUp(clock) ?: break
            pacer.awaitPermit(run.spec.catchUpTps)
            dispatch(draft)
        }
        if (!run.isStopRequested) {
            log.info { "따라잡기 완료, 실시간 구간으로 전환 runId=${run.runId} sent=${run.counters.snapshot().sent}" }
        }
    }

    private suspend fun realtime(dispatch: suspend (PaymentDraft) -> Unit) {
        while (!run.isStopRequested) {
            while (true) {
                val injection = run.injections.tryReceive().getOrNull() ?: break
                repeat(injection.count) { dispatch(generator.nextInjection(injection.scenario, clock.now())) }
            }
            val tps = run.realtimeTps
            if (tps == 0) {
                delay(IDLE_POLL_MS)
                continue
            }
            pacer.awaitPermit(tps)
            dispatch(generator.nextRealtime(clock.now()))
        }
    }

    private companion object {
        /** rate 0(쉬는 중)일 때 정지·주입·rate 변경을 확인하는 간격. */
        const val IDLE_POLL_MS = 100L
    }
}
