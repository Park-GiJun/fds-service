package com.gijun.fds.trafficbot.generation

import com.gijun.fds.trafficbot.scenario.SpikeInjection
import java.time.Instant

/**
 * 사용자별 승인 기록과 아직 넣지 못한 `SPIKE_10X`. 결제 결과에 따라 바뀌는 상태라 생성기가 아니라 작업자 쪽에 둔다.
 *
 * 사용자 `i`의 상태는 `i`를 맡은 작업자 하나만 만진다 (작업자 분할은 userIndex 기준, SIM001 §2.5).
 * 그래서 배열 칸마다 접근하는 코루틴이 하나뿐이고 잠금이 필요 없다.
 */
class ApprovedHistories(
    userCount: Int,
    private val rule: EligibilityRule,
) {
    private val histories = arrayOfNulls<ApprovedHistory>(userCount)
    private val pendingSpikes = arrayOfNulls<ArrayDeque<SpikeInjection>>(userCount)

    /** 승인된 거래를 기록한다. 기대 이상 거래는 FDS 도 baseline 에서 빼므로(PENDING) 봇도 넣지 않는다. */
    fun append(
        userIndex: Int,
        approvedAt: Instant,
        amount: Long,
    ) {
        val history = histories[userIndex] ?: ApprovedHistory().also { histories[userIndex] = it }
        history.append(approvedAt.toEpochMilli(), amount)
    }

    /** [at] 기준 자격이 있으면 최근 윈도우 최대치를, 없으면 `null`을 돌려준다 (F001 §5.2). */
    fun eligibleMaxAt(
        userIndex: Int,
        at: Instant,
    ): Long? {
        val history = histories[userIndex] ?: return null
        val atMillis = at.toEpochMilli()
        history.pruneBefore(atMillis - rule.windowMillis)
        val oldest = history.oldestAtMillis() ?: return null
        val isEligible = history.size >= rule.minSamples && atMillis - oldest >= rule.minSpanMillis
        return if (isEligible) history.maxAmount() else null
    }

    fun addPendingSpikes(
        userIndex: Int,
        spikes: List<SpikeInjection>,
    ) {
        if (spikes.isEmpty()) return
        val queue = pendingSpikes[userIndex] ?: ArrayDeque<SpikeInjection>().also { pendingSpikes[userIndex] = it }
        queue.addAll(spikes)
    }

    fun hasPendingSpike(userIndex: Int): Boolean = pendingSpikes[userIndex]?.isNotEmpty() == true

    fun takePendingSpike(userIndex: Int): SpikeInjection =
        checkNotNull(pendingSpikes[userIndex]?.removeFirstOrNull()) { "대기 중인 SPIKE 가 없다: userIndex=$userIndex" }

    /** 넣은 SPIKE 가 승인되지 못했으면(거절·실패) 다음 거래에 다시 넣는다. 시나리오 표본 수를 지키려는 것이다. */
    fun returnPendingSpike(
        userIndex: Int,
        spike: SpikeInjection,
    ) {
        val queue = pendingSpikes[userIndex] ?: ArrayDeque<SpikeInjection>().also { pendingSpikes[userIndex] = it }
        queue.addFirst(spike)
    }
}
