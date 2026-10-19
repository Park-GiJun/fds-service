package com.gijun.fds.trafficbot.generation

import java.time.Duration

/**
 * 봇이 **자기가 승인받은 거래 기록**으로 판단하는 baseline 자격 (F001 §5.2): 최근 [windowDays]일 표본이
 * `n ≥ minSamples` 그리고 `spanDays ≥ minSpanDays`. `SPIKE_10X`는 자격을 갖춘 뒤에만 넣는다 (SIM001 §4.1).
 *
 * FDS 의 룰셋을 읽지 않는다 (바깥 시스템). 값은 HOCON `sim.eligibility.*`에서 FDS 와 같게 맞춘다.
 */
data class EligibilityRule(
    val minSamples: Int,
    val minSpanDays: Int,
    val windowDays: Int,
) {
    init {
        require(minSamples >= 1) { "sim.eligibility.min-samples 는 1 이상이어야 한다: $minSamples" }
        require(minSpanDays >= 0) { "sim.eligibility.min-span-days 는 0 이상이어야 한다: $minSpanDays" }
        require(windowDays >= 1) { "sim.eligibility.window-days 는 1 이상이어야 한다: $windowDays" }
    }

    val windowMillis: Long get() = Duration.ofDays(windowDays.toLong()).toMillis()
    val minSpanMillis: Long get() = Duration.ofDays(minSpanDays.toLong()).toMillis()
}
