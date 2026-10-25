package com.gijun.fds.fakepg.domain.payment

import kotlin.random.Random

class ServerFailurePolicy(
    private val rate: Double,
    private val random: Random,
) {
    init {
        require(rate in 0.0..1.0) { "fake-pg.failure-rate 는 0 이상 1 이하여야 한다: $rate" }
    }

    fun isFailing(): Boolean = random.nextDouble() < rate
}
