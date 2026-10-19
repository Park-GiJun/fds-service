package com.gijun.fds.trafficbot.persona

/**
 * 페르소나 하나의 금액·빈도 파라미터 (SIM001 §3.1). 기본값은 HOCON, 실행 시작 요청에서 덮어쓸 수 있다 (§3.2).
 *
 * @property medianKrw log-normal 금액 분포의 중앙값 (원)
 * @property sigma log-normal 의 σ (ln 단위). 고정 금액 페르소나는 0
 * @property dailyRate 하루 평균 거래 수 (Poisson λ)
 * @property fixedAmountsKrw 고정 금액 후보. 비어 있지 않으면 사용자마다 이 중 2~3종을 골라 그 금액으로만 결제한다 (`SUBSCRIBER`)
 */
data class PersonaParameters(
    val medianKrw: Long,
    val sigma: Double,
    val dailyRate: Double,
    val fixedAmountsKrw: List<Long> = emptyList(),
) {
    init {
        require(medianKrw >= KrwAmounts.MIN_KRW) { "medianKrw 는 ${KrwAmounts.MIN_KRW}원 이상이어야 한다: $medianKrw" }
        require(sigma >= 0.0 && sigma.isFinite()) { "sigma 는 0 이상이어야 한다: $sigma" }
        require(dailyRate > 0.0 && dailyRate.isFinite()) { "dailyRate 는 0 보다 커야 한다: $dailyRate" }
        require(fixedAmountsKrw.all { it >= KrwAmounts.MIN_KRW }) { "fixedAmountsKrw 는 모두 ${KrwAmounts.MIN_KRW}원 이상이어야 한다" }
        require(fixedAmountsKrw.isEmpty() || fixedAmountsKrw.distinct().size >= MIN_FIXED_KINDS) {
            "fixedAmountsKrw 는 비어 있거나 서로 다른 금액이 $MIN_FIXED_KINDS 개 이상이어야 한다"
        }
    }

    val isFixedAmount: Boolean get() = fixedAmountsKrw.isNotEmpty()

    companion object {
        /** 고정 금액 페르소나는 사용자마다 2~3종을 고른다 (SIM001 §3.1). */
        const val MIN_FIXED_KINDS = 2
        const val MAX_FIXED_KINDS = 3
    }
}
