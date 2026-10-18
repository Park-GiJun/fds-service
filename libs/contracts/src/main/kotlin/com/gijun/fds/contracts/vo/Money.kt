package com.gijun.fds.contracts.vo

/**
 * 금액. 원 단위 정수 + 통화 코드 (CLAUDE.md 도메인 값 규칙). 부동소수점을 쓰지 않는다.
 *
 * 음수는 만들 수 없다. "0 원 거래"를 계약 위반으로 볼지는 소비자가 정한다 (F001 §5.5: 금액 ≤ 0 → DLT).
 */
data class Money(
    val amount: Long,
    val currency: String,
) {
    init {
        require(amount >= 0) { "금액은 음수일 수 없다: $amount" }
        require(CURRENCY_CODE.matches(currency)) { "통화 코드는 ISO 4217 세 글자 대문자여야 한다: $currency" }
    }

    companion object {
        const val KRW = "KRW"
        private val CURRENCY_CODE = Regex("[A-Z]{3}")

        fun krw(amount: Long): Money = Money(amount, KRW)
    }
}
