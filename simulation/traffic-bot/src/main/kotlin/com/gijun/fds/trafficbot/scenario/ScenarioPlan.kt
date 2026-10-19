package com.gijun.fds.trafficbot.scenario

import java.time.Duration
import java.time.Instant
import kotlin.math.pow

/**
 * 주입 계획: 어떤 사용자에게 어떤 가상 시각에 어떤 시나리오 (SIM001 §4.1). 실행 시작 때 트래픽보다 먼저 seed 로 만든다.
 * 키는 userIndex 다. 시나리오 대상은 몇백 명뿐이라 Map 으로 둔다.
 *
 * @property spikeCandidates `SPIKE_10X`를 넣을 수 있는 사용자 (실시간 즉석 주입도 여기서 고른다)
 * @property legitCandidates `LEGIT_BIG_PURCHASE`를 넣을 수 있는 사용자
 */
class ScenarioPlan(
    val spikesByUser: Map<Int, List<SpikeInjection>>,
    val legitPurchasesByUser: Map<Int, List<LegitPurchaseInjection>>,
    val driftsByUser: Map<Int, DriftWindow>,
    val coldLargesByUser: Map<Int, ColdLargeInjection>,
    val spikeCandidates: List<Int>,
    val legitCandidates: List<Int>,
) {
    val spikeCount: Int get() = spikesByUser.values.sumOf { it.size }
    val legitPurchaseCount: Int get() = legitPurchasesByUser.values.sumOf { it.size }
}

/**
 * `SPIKE_10X` 1건. [plannedAt]에 그 사용자의 거래 1건을 더 만들고, 그때 자격이 있으면 그 거래를 SPIKE 로 바꾼다.
 * 자격이 없으면 그 거래는 `NORMAL`로 나가고, SPIKE 는 자격을 갖춘 뒤 첫 거래로 미룬다. 금액 = 최근 90일 최대치 × [multiplier].
 * 배수를 계획 때 뽑아 두는 이유: 실제로 넣는 시점은 승인 결과에 달려 있어서, 그때 난수를 뽑으면 소비 순서가 흔들린다.
 */
data class SpikeInjection(
    val plannedAt: Instant,
    val multiplier: Double,
)

/** `LEGIT_BIG_PURCHASE` 1건. [plannedAt]에 그 사용자의 [amount]짜리 거래를 1건 더 만든다. */
data class LegitPurchaseInjection(
    val plannedAt: Instant,
    val amount: Long,
)

/**
 * `COLD_LARGE` 1건. 신규 가입 사용자에게 [plannedAt](가입 직후)에 [amount]짜리 거래를 1건 더 만든다.
 * 그 전에 자연 거래가 4건 쌓이면 5번째 거래를 이것으로 바꾼다. 어느 쪽이든 첫 5건 안이다 (SIM001 §4.1).
 */
data class ColdLargeInjection(
    val plannedAt: Instant,
    val amount: Long,
)

/**
 * `DRIFT` 기간: [startAt]부터 4주 동안 주마다 금액 중앙값이 10%씩 오른다 (1주차 ×1.1 … 4주차 ×1.1⁴).
 * 기간이 끝난 뒤에도 금액 수준은 마지막 주에 머문다 (옮겨 간 baseline). 그 거래는 `NORMAL`이다.
 */
data class DriftWindow(
    val startAt: Instant,
) {
    val endAt: Instant get() = startAt.plus(Duration.ofDays(WEEKS * DAYS_PER_WEEK))

    fun isInWindow(at: Instant): Boolean = !at.isBefore(startAt) && at.isBefore(endAt)

    /** 금액 배수. 기간 전이면 1. */
    fun multiplierAt(at: Instant): Double {
        if (at.isBefore(startAt)) return 1.0
        val week = minOf(WEEKS - 1, Duration.between(startAt, at).toDays() / DAYS_PER_WEEK)
        return WEEKLY_GROWTH.pow((week + 1).toInt())
    }

    companion object {
        const val WEEKS = 4L
        const val DAYS_PER_WEEK = 7L
        const val WEEKLY_GROWTH = 1.1
        val LENGTH: Duration = Duration.ofDays(WEEKS * DAYS_PER_WEEK)
    }
}
