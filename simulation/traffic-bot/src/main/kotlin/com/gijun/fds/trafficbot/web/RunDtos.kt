package com.gijun.fds.trafficbot.web

import com.gijun.fds.contracts.message.RunStartedV1
import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.contracts.vo.SimulationPhase
import com.gijun.fds.trafficbot.persona.Persona
import com.gijun.fds.trafficbot.run.Run
import com.gijun.fds.trafficbot.run.RunStatus
import com.gijun.fds.trafficbot.run.StartRunCommand

/** `POST /api/sim/runs` 본문 = 실행 명세 초안 (SIM001 §5.1). 빠진 값은 HOCON 기본값을 쓴다. */
data class StartRunRequest(
    val seed: Long? = null,
    val userCount: Int? = null,
    val personaMix: Map<Persona, Int>? = null,
    val personas: Map<Persona, PersonaOverrideRequest>? = null,
    val scenarioQuantities: Map<Scenario, Int>? = null,
    val catchUpTps: Int? = null,
    val catchUpDays: Int? = null,
    val realtimeTps: Int? = null,
    val stopAfterCatchUp: Boolean? = null,
) {
    data class PersonaOverrideRequest(
        val medianKrw: Long? = null,
        val sigma: Double? = null,
        val dailyRate: Double? = null,
        val fixedAmountsKrw: List<Long>? = null,
    )

    fun toCommand(): StartRunCommand =
        StartRunCommand(
            seed = seed,
            userCount = userCount,
            personaMix = personaMix,
            personas =
                personas?.mapValues { (_, override) ->
                    StartRunCommand.PersonaOverride(
                        medianKrw = override.medianKrw,
                        sigma = override.sigma,
                        dailyRate = override.dailyRate,
                        fixedAmountsKrw = override.fixedAmountsKrw,
                    )
                },
            scenarioQuantities = scenarioQuantities,
            catchUpTps = catchUpTps,
            catchUpDays = catchUpDays,
            realtimeTps = realtimeTps,
            stopAfterCatchUp = stopAfterCatchUp,
        )
}

data class StartRunResponse(
    val runId: String,
)

/** `PATCH /api/sim/runs/{runId}/rate` 본문. 0 이면 실시간 발행을 쉰다. */
data class UpdateRateRequest(
    val tps: Int,
)

/** `POST /api/sim/runs/{runId}/injections` 본문. `SPIKE_10X`, `LEGIT_BIG_PURCHASE`만 받는다. */
data class InjectScenarioRequest(
    val scenario: Scenario,
    val count: Int,
)

data class InjectScenarioResponse(
    val runId: String,
    val scenario: Scenario,
    val count: Int,
)

/**
 * `GET /api/sim/runs/{runId}` 응답: 상태, 현재 구간, 진행 카운터, 실행 명세 (§5.1).
 *
 * @property spec 발행한 실행 명세(`sim.run.started.v1` 페이로드) 그대로
 */
data class RunResponse(
    val runId: String,
    val status: RunStatus,
    val phase: SimulationPhase,
    val realtimeTps: Int,
    val stopAfterCatchUp: Boolean,
    val counters: RunCountersResponse,
    val spec: RunStartedV1,
) {
    data class RunCountersResponse(
        val sent: Long,
        val approved: Long,
        val declined: Long,
        val failed: Long,
        val groundTruthPublished: Long,
        val approvedByScenario: Map<Scenario, Long>,
    )

    companion object {
        fun from(run: Run): RunResponse {
            val counters = run.counters.snapshot()
            return RunResponse(
                runId = run.runId,
                status = run.status,
                phase = run.phase,
                realtimeTps = run.realtimeTps,
                stopAfterCatchUp = run.spec.stopAfterCatchUp,
                counters =
                    RunCountersResponse(
                        sent = counters.sent,
                        approved = counters.approved,
                        declined = counters.declined,
                        failed = counters.failed,
                        groundTruthPublished = counters.groundTruthPublished,
                        approvedByScenario = counters.approvedByScenario,
                    ),
                spec = run.startedEvent,
            )
        }
    }
}

data class ErrorResponse(
    val code: String,
    val message: String,
)
