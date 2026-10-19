package com.gijun.fds.trafficbot.generation

import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.contracts.vo.SimulationPhase
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.trafficbot.scenario.SpikeInjection
import java.time.Instant
import java.util.UUID

/**
 * 생성기가 만든 결제 1건의 초안. 결제 결과와 무관하게 seed 로 정해지는 부분만 담는다.
 *
 * `SPIKE_10X`는 아직 반영되지 않았다: 자격과 최근 최대치는 앞선 결제의 승인 결과로 정해지므로, 그 사용자를 맡은 작업자가
 * 보내기 직전에 [armedSpikes]를 보고 정한다.
 *
 * @property ordinal 사용자 안 거래 순번 (0부터). `COLD_LARGE`의 "첫 5건"과 `Idempotency-Key`가 이 값에 기댄다
 * @property eventAt 거래 시각. `CATCH_UP`이면 가상 시각(`simulatedApprovedAt`), `REALTIME`이면 생성 시각
 * @property phase 생성 시점의 구간. 정답에 그대로 싣는다
 * @property scenario 생성기가 정한 시나리오 (`NORMAL`, `DRIFT`, `COLD_LARGE`, `LEGIT_BIG_PURCHASE`)
 * @property armedSpikes 이번 거래 시각에 계획 시각이 지난 `SPIKE_10X`. 작업자가 대기열에 넣는다
 */
data class PaymentDraft(
    val userIndex: Int,
    val userId: UserId,
    val ordinal: Long,
    val eventAt: Instant,
    val phase: SimulationPhase,
    val amount: Long,
    val scenario: Scenario,
    val armedSpikes: List<SpikeInjection>,
    val merchantId: String,
    val mcc: String,
    val channel: String,
    val country: String,
    val cardMasked: String,
    val idempotencyKey: UUID,
)
