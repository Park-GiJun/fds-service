package com.gijun.fds.trafficbot.domain.run

import kotlin.random.Random

class RunRandom(
    private val seed: Long,
) {
    fun forPopulation(): Random = stream(POPULATION, 0)

    fun forPlan(): Random = stream(PLAN, 0)

    fun forUser(index: Int): Random {
        require(index >= 0) { "사용자 index 는 0 이상이어야 한다: $index" }
        return stream(USER, index.toLong())
    }

    fun forRealtime(): Random = stream(REALTIME, 0)

    private fun stream(
        tag: Long,
        index: Long,
    ): Random = Random(mix(mix(mix(seed) + tag) + index))

    private companion object {
        const val POPULATION = 1L
        const val PLAN = 2L
        const val USER = 3L
        const val REALTIME = 4L

        const val GOLDEN_GAMMA = -0x61C8864680B583EBL
        const val MIX_1 = -0x40A7B892E31B1A47L
        const val MIX_2 = -0x6B2FB644ECCEEE15L

        fun mix(value: Long): Long {
            var z = value + GOLDEN_GAMMA
            z = (z xor (z ushr 30)) * MIX_1
            z = (z xor (z ushr 27)) * MIX_2
            return z xor (z ushr 31)
        }
    }
}
