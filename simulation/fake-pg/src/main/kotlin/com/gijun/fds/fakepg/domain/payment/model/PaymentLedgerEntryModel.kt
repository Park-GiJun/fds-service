package com.gijun.fds.fakepg.domain.payment.model

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.fakepg.domain.payment.enums.PaymentLedgerEntryType
import java.time.Instant
import java.util.UUID

data class PaymentLedgerEntryModel(
    val idempotencyKey: UUID,
    val type: PaymentLedgerEntryType,
    val txnId: TxnId,
    val userId: UserId,
    val money: Money,
    val approvedAt: Instant?,
) {
    fun sameBodyAs(request: PaymentRequestModel): Boolean = userId == request.userId && money == request.money

    fun published(): PaymentLedgerEntryModel = copy(type = PaymentLedgerEntryType.PUBLISHED)

    companion object {
        fun authorized(
            idempotencyKey: UUID,
            txnId: TxnId,
            request: PaymentRequestModel,
            approvedAt: Instant,
        ): PaymentLedgerEntryModel =
            PaymentLedgerEntryModel(
                idempotencyKey = idempotencyKey,
                type = PaymentLedgerEntryType.AUTHORIZED,
                txnId = txnId,
                userId = request.userId,
                money = request.money,
                approvedAt = approvedAt,
            )
    }
}
