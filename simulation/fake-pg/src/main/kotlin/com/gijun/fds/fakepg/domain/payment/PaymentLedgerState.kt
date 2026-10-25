package com.gijun.fds.fakepg.domain.payment

/**
 * 한 `Idempotency-Key`의 현재 상태. 원장은 append-only 라 상태를 행에 두지 않고 그 키의 기록들로 판단한다 (SIM001 §6.1).
 */
sealed interface PaymentLedgerState {
    /** 기록이 없다. 처음 온 요청이다. */
    data object New : PaymentLedgerState

    /** 판정 기록이 있는 상태. [entry]는 이 상태를 정한 기록이다. */
    sealed interface Recorded : PaymentLedgerState {
        val entry: PaymentLedgerEntryModel
    }

    /** 승인했지만 발행 ack 를 받지 못했다 (이전 시도가 발행 중 실패). 같은 `txnId`로 다시 발행한다. */
    data class Authorized(
        override val entry: PaymentLedgerEntryModel,
    ) : Recorded

    /** 발행까지 끝났다. 다시 발행하지 않는다. */
    data class Published(
        override val entry: PaymentLedgerEntryModel,
    ) : Recorded

    /** 거절했다. 이벤트는 없다. */
    data class Declined(
        override val entry: PaymentLedgerEntryModel,
    ) : Recorded

    companion object {
        /** `PUBLISHED`가 있으면 `AUTHORIZED`보다 앞선다. 판정 기록은 키당 하나뿐이다 (uq_payment_ledger_key_decision). */
        fun of(entries: List<PaymentLedgerEntryModel>): PaymentLedgerState {
            fun find(type: PaymentLedgerEntryType) = entries.firstOrNull { it.entryType == type }
            find(PaymentLedgerEntryType.PUBLISHED)?.let { return Published(it) }
            find(PaymentLedgerEntryType.DECLINED)?.let { return Declined(it) }
            find(PaymentLedgerEntryType.AUTHORIZED)?.let { return Authorized(it) }
            return New
        }
    }
}
