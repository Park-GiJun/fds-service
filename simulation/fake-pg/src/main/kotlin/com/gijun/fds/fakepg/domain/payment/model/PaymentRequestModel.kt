package com.gijun.fds.fakepg.domain.payment.model

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.fakepg.domain.payment.enums.Channel
import com.gijun.fds.fakepg.shared.domain.exception.InvalidPaymentRequestException
import java.time.Instant

data class PaymentRequestModel(
    val userId: UserId,
    val merchantId: String,
    val mcc: String,
    val money: Money,
    val channel: Channel,
    val country: String,
    val cardMasked: String,
    val simulatedApprovedAt: Instant?,
) {
    init {
        validate(money.amount > 0) { "결제 금액은 0보다 커야 한다: ${money.amount}" }
        validate(MCC.matches(mcc)) { "mcc 는 숫자 4자리여야 한다: $mcc" }
        validate(COUNTRY.matches(country)) { "country 는 대문자 2자리여야 한다: $country" }
        validate(merchantId.isNotBlank()) { "merchantId 는 비어 있을 수 없다" }
        validate(cardMasked.isNotBlank()) { "cardMasked 는 비어 있을 수 없다" }
    }

    private inline fun validate(
        condition: Boolean,
        reason: () -> String,
    ) {
        if (!condition) throw InvalidPaymentRequestException(reason())
    }

    companion object {
        private val MCC = Regex("""\d{4}""")
        private val COUNTRY = Regex("[A-Z]{2}")
    }
}
