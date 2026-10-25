package com.gijun.fds.fakepg.domain.payment

sealed interface PaymentLedgerState {
    data object New : PaymentLedgerState

    sealed interface Recorded : PaymentLedgerState {
        val entry: PaymentLedgerEntryModel
    }

    data class Authorized(
        override val entry: PaymentLedgerEntryModel,
    ) : Recorded

    data class Published(
        override val entry: PaymentLedgerEntryModel,
    ) : Recorded

    data class Declined(
        override val entry: PaymentLedgerEntryModel,
    ) : Recorded

    companion object {
        fun of(entries: List<PaymentLedgerEntryModel>): PaymentLedgerState {
            fun find(type: PaymentLedgerEntryType) = entries.firstOrNull { it.entryType == type }
            find(PaymentLedgerEntryType.PUBLISHED)?.let { return Published(it) }
            find(PaymentLedgerEntryType.DECLINED)?.let { return Declined(it) }
            find(PaymentLedgerEntryType.AUTHORIZED)?.let { return Authorized(it) }
            return New
        }
    }
}
