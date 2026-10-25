package com.gijun.fds.fakepg.domain.payment

import com.gijun.fds.contracts.message.TransactionAuthorizedV1
import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import java.time.Instant

/**
 * 결제 요청 한 건의 내용 (SIM001 §6.1). web DTO 와 분리해 service 가 HTTP 를 모르게 한다.
 *
 * @property simulatedApprovedAt 봇이 `CATCH_UP` 구간에서만 보내는 가상 승인 시각 (SIM001 §2.4)
 */
data class PaymentModel(
    val userId: UserId,
    val merchantId: String,
    val mcc: String,
    val money: Money,
    val channel: String,
    val country: String,
    val cardMasked: String,
    val simulatedApprovedAt: Instant?,
) {
    init {
        // 원장(chk_payment_ledger_amount_positive)이 받지 않는 금액을 요청 단계에서 막는다.
        require(money.amount > 0) { "결제 금액은 0 보다 커야 한다: ${money.amount}" }
    }

    /**
     * 원장 기록이 이 결제의 것인지 본다. 원장에 있는 `userId`·금액·통화만 비교한다 (SIM001 §6.1 구현 규칙).
     * 다르면 같은 `Idempotency-Key`를 다른 결제에 다시 쓴 것이다.
     */
    fun isSamePaymentAs(entry: PaymentLedgerEntryModel): Boolean = userId == entry.userId && money == entry.money

    /** 승인 이벤트 페이로드. `txnId`·`approvedAt`은 원장 판정 기록의 값을 쓴다. */
    fun toAuthorizedEvent(
        txnId: TxnId,
        approvedAt: Instant,
    ): TransactionAuthorizedV1 =
        TransactionAuthorizedV1(
            txnId = txnId,
            userId = userId,
            cardMasked = cardMasked,
            merchantId = merchantId,
            mcc = mcc,
            amount = money.amount,
            currency = money.currency,
            channel = channel,
            country = country,
            approvedAt = approvedAt,
        )
}
