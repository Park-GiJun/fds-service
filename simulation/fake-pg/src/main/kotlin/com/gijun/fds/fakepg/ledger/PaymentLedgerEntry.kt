package com.gijun.fds.fakepg.ledger

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import java.time.Instant
import java.util.UUID

/**
 * `payment_ledger` 기록 한 줄 (SIM001 §6.1). 기록은 추가만 하고 고치지 않는다.
 * 한 줄만 읽어도 어떤 결제인지 알 수 있도록 모든 기록에 `userId`·금액·통화를 싣는다.
 *
 * @property txnId `DECLINED` 이면 `null`
 * @property approvedAt `AUTHORIZED` · `PUBLISHED` 일 때만 있다
 */
data class PaymentLedgerEntry(
    val idempotencyKey: UUID,
    val entryType: PaymentLedgerEntryType,
    val txnId: TxnId?,
    val userId: UserId,
    val money: Money,
    val approvedAt: Instant?,
)

enum class PaymentLedgerEntryType {
    /** 승인 판정, txnId 발급. 아직 발행 ack 를 받지 못했다. 재시도하면 이 txnId 로 다시 발행한다. */
    AUTHORIZED,

    /** 거절 판정. 이벤트가 없다. */
    DECLINED,

    /** 발행 ack 를 받았다. 재요청에는 이 txnId 를 그대로 돌려준다. */
    PUBLISHED,
}

/** 한 Idempotency-Key 의 기록들. 현재 상태는 기록들로 판단한다 (SIM001 §6.1). */
data class PaymentLedgerHistory(
    val entries: List<PaymentLedgerEntry>,
) {
    val published: PaymentLedgerEntry? get() = entryOf(PaymentLedgerEntryType.PUBLISHED)
    val declined: PaymentLedgerEntry? get() = entryOf(PaymentLedgerEntryType.DECLINED)
    val authorized: PaymentLedgerEntry? get() = entryOf(PaymentLedgerEntryType.AUTHORIZED)

    // 키 · 기록 종류마다 하나뿐이다 (uq_payment_ledger_key_entry).
    private fun entryOf(type: PaymentLedgerEntryType): PaymentLedgerEntry? = entries.firstOrNull { it.entryType == type }
}
