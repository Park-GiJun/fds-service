package com.gijun.fds.fakepg.domain.payment

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import java.time.Instant
import java.util.UUID

/**
 * 결제 원장 기록 한 줄 (SIM001 §6.1). 기록 하나만 읽어도 무슨 결제인지 알 수 있게 사용자·금액을 모두 싣는다.
 * `id` · `createdAt`은 DB 가 채우므로 두지 않는다.
 */
data class PaymentLedgerEntryModel(
    val idempotencyKey: UUID,
    val entryType: PaymentLedgerEntryType,
    val txnId: TxnId?,
    val userId: UserId,
    val money: Money,
    val approvedAt: Instant?,
) {
    init {
        // DB 제약과 같은 규칙을 만들 때 막는다 (chk_payment_ledger_amount_positive · chk_payment_ledger_txn_id).
        require(money.amount > 0) { "원장 금액은 0 보다 커야 한다: ${money.amount}" }
        val declined = entryType == PaymentLedgerEntryType.DECLINED
        require(declined == (txnId == null)) { "txnId 는 DECLINED 일 때만 없다: $entryType, $txnId" }
        require(declined == (approvedAt == null)) { "approvedAt 은 DECLINED 일 때만 없다: $entryType, $approvedAt" }
    }
}
