package com.gijun.fds.trafficbot.domain.user

import com.gijun.fds.contracts.message.EligibilitySpecV1

data class EligibilityRule(
    val minCount: Int,
    val minSpanDays: Int,
    val windowDays: Int,
) {
    init {
        require(minCount >= 1) { "minCount 는 1 이상이어야 한다: $minCount" }
        require(minSpanDays >= 0) { "minSpanDays 는 0 이상이어야 한다: $minSpanDays" }
        require(windowDays >= minSpanDays) { "windowDays 는 minSpanDays 이상이어야 한다: $windowDays < $minSpanDays" }
    }

    fun toSpecV1(): EligibilitySpecV1 =
        EligibilitySpecV1(
            minCount = minCount,
            minSpanDays = minSpanDays,
            windowDays = windowDays,
        )
}
