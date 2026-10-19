package com.gijun.fds.trafficbot.persona

import kotlin.math.roundToLong

/** 봇이 만드는 금액 규칙 (SIM001 §3.1): 100원 단위로 반올림하고 최소 100원. 금액은 `Long`(원)이다. */
object KrwAmounts {
    const val MIN_KRW = 100L
    private const val UNIT_KRW = 100.0

    /** 통계 계산으로 나온 실수 금액을 100원 단위 `Long`으로 바꾼다. 부동소수점은 이 경계 안쪽에서만 쓴다. */
    fun roundToHundred(raw: Double): Long {
        require(raw.isFinite()) { "금액 계산 결과가 유한하지 않다: $raw" }
        return maxOf(MIN_KRW, (raw / UNIT_KRW).roundToLong() * UNIT_KRW.toLong())
    }
}
