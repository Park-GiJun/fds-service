package com.gijun.fds.fakepg.domain.payment

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import java.time.Instant
import java.util.UUID

data class PaymentLedgerEntryModel(
    val idempotencyKey: UUID,
    val entryType: PaymentLedgerEntryType,
    val txnId: TxnId?,
    val userId: UserId,
    val money: Money,
    val approvedAt: Instant?,
) {
    init {
        require(money.amount > 0) { "원장 금액은 0 보다 커야 한다: ${money.amount}" }
        val declined = entryType == PaymentLedgerEntryType.DECLINED
        require(declined == (txnId == null)) { "txnId 는 DECLINED 일 때만 없다: $entryType, $txnId" }
        require(declined == (approvedAt == null)) { "approvedAt 은 DECLINED 일 때만 없다: $entryType, $approvedAt" }
    }
}
