package com.gijun.fds.contracts.vo

enum class Scenario(
    val isExpectedAnomaly: Boolean,
) {
    NORMAL(false),
    SPIKE_10X(true),
    DRIFT(false),
    COLD_LARGE(true),
    LEGIT_BIG_PURCHASE(false),
}
