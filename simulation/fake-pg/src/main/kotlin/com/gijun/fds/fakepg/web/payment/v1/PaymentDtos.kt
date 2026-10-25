package com.gijun.fds.fakepg.web.payment.v1

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModel
import com.gijun.fds.fakepg.domain.payment.PaymentModel
import com.gijun.fds.fakepg.exception.InvalidPaymentRequestException
import java.time.Instant

data class PaymentRequest(
    val userId: String,
    val merchantId: String,
    val mcc: String,
    val amount: Long,
    val currency: String,
    val channel: String,
    val country: String,
    val cardMasked: String,
    val simulatedApprovedAt: Instant? = null,
) {
    fun toModel(): PaymentModel =
        try {
            PaymentModel(
                userId = UserId(userId),
                merchantId = merchantId,
                mcc = mcc,
                money = Money(amount, currency),
                channel = channel,
                country = country,
                cardMasked = cardMasked,
                simulatedApprovedAt = simulatedApprovedAt,
            )
        } catch (e: IllegalArgumentException) {
            throw InvalidPaymentRequestException(e.message ?: "결제 요청이 계약에 맞지 않는다", e)
        }
}

data class PaymentResponse(
    val status: String,
    val txnId: String,
    val approvedAt: Instant,
) {
    companion object {
        private const val APPROVED = "APPROVED"

        fun from(entry: PaymentLedgerEntryModel): PaymentResponse =
            PaymentResponse(
                status = APPROVED,
                txnId = checkNotNull(entry.txnId) { "승인 기록에 txnId 가 없다" }.value,
                approvedAt = checkNotNull(entry.approvedAt) { "승인 기록에 approvedAt 이 없다" },
            )
    }
}
