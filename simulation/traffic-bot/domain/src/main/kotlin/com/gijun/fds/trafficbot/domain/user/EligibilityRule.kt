package com.gijun.fds.trafficbot.domain.user

import com.gijun.fds.contracts.message.EligibilitySpecV1

data class EligibilityRule(
    val minCount: Int,
    val minSpanDays: Int,
    val windowDays: Int,
) {
    init {
        require(minCount >= 1) { "minCount must be >= 1: $minCount" }
        require(minSpanDays >= 0) { "minSpanDays must be >= 0: $minSpanDays" }
        require(windowDays >= minSpanDays) { "windowDays must be >= minSpanDays: $windowDays < $minSpanDays" }
    }

    fun toSpecV1(): EligibilitySpecV1 =
        EligibilitySpecV1(
            minCount = minCount,
            minSpanDays = minSpanDays,
            windowDays = windowDays,
        )
}
