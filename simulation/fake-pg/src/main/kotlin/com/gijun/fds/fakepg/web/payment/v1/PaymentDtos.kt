package com.gijun.fds.fakepg.web.payment.v1

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModel
import com.gijun.fds.fakepg.domain.payment.PaymentModel
import com.gijun.fds.fakepg.exception.InvalidPaymentRequestException
import java.time.Instant

/**
 * 결제 요청 본문 (SIM001 §6.1). 금액은 원 단위 정수다.
 *
 * @property simulatedApprovedAt 선택. 봇이 `CATCH_UP` 구간에서만 보낸다 (SIM001 §2.4)
 */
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
    /** 값 객체 검증(빈 userId, 0 이하 금액, 잘못된 통화)에 걸리면 400 으로 바꾼다. */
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

/** 결제 응답. 같은 `Idempotency-Key`로 다시 보내면 같은 `txnId`·`approvedAt`이 돌아온다. */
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
