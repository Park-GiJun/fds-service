package com.gijun.fds.trafficbot.run

import com.gijun.fds.contracts.message.GroundTruthRecordedV1
import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.contracts.vo.SimulationPhase
import com.gijun.fds.trafficbot.generation.ApprovedHistories
import com.gijun.fds.trafficbot.generation.PaymentDraft
import com.gijun.fds.trafficbot.kafka.SimulationEventPublisher
import com.gijun.fds.trafficbot.payment.PaymentRequest
import com.gijun.fds.trafficbot.payment.PaymentResult
import com.gijun.fds.trafficbot.payment.PaymentSender
import com.gijun.fds.trafficbot.persona.KrwAmounts
import com.gijun.fds.trafficbot.scenario.SpikeInjection

/**
 * 결제 초안 1건을 끝까지 처리한다: SPIKE 반영 → fake-pg 결제(재시도 포함) → 승인이면 정답 발행(ack 대기) → 승인 기록.
 *
 * 같은 사용자의 초안은 한 작업자가 순서대로 부른다 ([PaymentDispatcher]). 그래서 이 사용자의 앞 결제 결과가 이미
 * [histories]에 반영된 상태에서 자격을 판단한다 (SIM001 §2.5 사용자별 순서).
 */
class PaymentWorkflow(
    private val runId: String,
    private val sender: PaymentSender,
    private val publisher: SimulationEventPublisher,
    private val histories: ApprovedHistories,
    private val counters: RunCounters,
) {
    suspend fun submit(draft: PaymentDraft) {
        val userIndex = draft.userIndex
        histories.addPendingSpikes(userIndex, draft.armedSpikes)
        val spike = takeSpikeIfEligible(draft)
        val amount = if (spike == null) draft.amount else spike.second
        val scenario = if (spike == null) draft.scenario else Scenario.SPIKE_10X

        counters.recordSent()
        when (val result = sender.send(draft.idempotencyKey, draft.toRequest(amount))) {
            is PaymentResult.Approved -> {
                // SIM001 §4.2: 정답은 승인 응답 뒤에, ack 를 받을 때까지 기다려 발행한다.
                publisher.publishGroundTruthRecorded(
                    draft.userId,
                    GroundTruthRecordedV1(
                        runId = runId,
                        phase = draft.phase,
                        txnId = result.txnId,
                        scenario = scenario,
                        expectedAnomaly = scenario.isExpectedAnomaly,
                    ),
                )
                counters.recordApproved(scenario)
                counters.recordGroundTruthPublished()
                // 이상으로 잡혀야 할 거래는 FDS 도 baseline 에서 뺀다(PENDING). 봇의 최근 최대치에도 넣지 않는다.
                if (!scenario.isExpectedAnomaly) histories.append(userIndex, result.approvedAt, amount)
            }

            PaymentResult.Declined -> {
                counters.recordDeclined()
                spike?.let { histories.returnPendingSpike(userIndex, it.first) }
            }

            PaymentResult.Failed -> {
                counters.recordFailed()
                spike?.let { histories.returnPendingSpike(userIndex, it.first) }
            }
        }
    }

    /** 대기 중인 SPIKE 가 있고 이번 거래가 `NORMAL`이며 자격이 있으면 SPIKE 하나를 꺼내 금액을 정한다 (SIM001 §4.1). */
    private fun takeSpikeIfEligible(draft: PaymentDraft): Pair<SpikeInjection, Long>? {
        if (draft.scenario != Scenario.NORMAL || !histories.hasPendingSpike(draft.userIndex)) return null
        val recentMax = histories.eligibleMaxAt(draft.userIndex, draft.eventAt) ?: return null
        val spike = histories.takePendingSpike(draft.userIndex)
        return spike to KrwAmounts.roundToHundred(recentMax * spike.multiplier)
    }

    private fun PaymentDraft.toRequest(amount: Long): PaymentRequest =
        PaymentRequest(
            userId = userId.value,
            merchantId = merchantId,
            mcc = mcc,
            amount = amount,
            currency = Money.KRW,
            channel = channel,
            country = country,
            cardMasked = cardMasked,
            // SIM001 §2.4: 가상 시각은 따라잡기 구간에서만 보낸다.
            simulatedApprovedAt = if (phase == SimulationPhase.CATCH_UP) eventAt else null,
        )
}
