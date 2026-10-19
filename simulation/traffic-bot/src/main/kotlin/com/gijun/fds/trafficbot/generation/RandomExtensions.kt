package com.gijun.fds.trafficbot.generation

import kotlin.random.Random

/*
 * 분포 표본. 재현성 때문에 StrictMath 를 쓴다: Math.log·cos 는 플랫폼마다 마지막 비트가 다를 수 있다 (SIM001 §2.3).
 * 호출마다 소비하는 난수 개수가 고정이다 (표준정규 2개, 지수 1개).
 */

/** 표준정규 표본 (Box–Muller). */
fun Random.nextStandardNormal(): Double {
    val u1 = 1.0 - nextDouble() // (0, 1]: ln(0) 방지
    val u2 = nextDouble()
    return StrictMath.sqrt(-2.0 * StrictMath.log(u1)) * StrictMath.cos(2.0 * StrictMath.PI * u2)
}

/** 평균 `1 / rate`인 지수분포 표본. Poisson 도착의 도착 간격이다. */
fun Random.nextExponential(rate: Double): Double {
    require(rate > 0.0) { "rate 는 0 보다 커야 한다: $rate" }
    return -StrictMath.log(1.0 - nextDouble()) / rate
}

/** `[from, until)` 균등 실수. */
fun Random.nextUniform(
    from: Double,
    until: Double,
): Double = from + (until - from) * nextDouble()

/** 결정적 셔플 (Fisher–Yates). 표준 라이브러리 구현이 바뀌어도 seed 결과가 바뀌지 않게 직접 둔다. */
fun Random.shuffled(values: IntArray): IntArray {
    val result = values.copyOf()
    for (i in result.lastIndex downTo 1) {
        val j = nextInt(i + 1)
        val tmp = result[i]
        result[i] = result[j]
        result[j] = tmp
    }
    return result
}
