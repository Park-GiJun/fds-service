package com.gijun.fds.fakepg.domain.payment

import com.gijun.fds.contracts.message.TransactionAuthorizedV1
import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import java.time.Instant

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
        require(money.amount > 0) { "결제 금액은 0 보다 커야 한다: ${money.amount}" }
    }

    fun isSamePaymentAs(entry: PaymentLedgerEntryModel): Boolean = userId == entry.userId && money == entry.money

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
