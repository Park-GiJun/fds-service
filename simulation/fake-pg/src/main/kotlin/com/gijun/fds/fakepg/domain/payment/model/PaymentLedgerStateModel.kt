package com.gijun.fds.fakepg.domain.payment.model

import com.gijun.fds.fakepg.domain.payment.enums.PaymentLedgerEntryType

sealed interface PaymentLedgerStateModel {
    data object Empty : PaymentLedgerStateModel

    data class Authorized(
        val entry: PaymentLedgerEntryModel,
    ) : PaymentLedgerStateModel

    data class Published(
        val entry: PaymentLedgerEntryModel,
    ) : PaymentLedgerStateModel

    fun matches(request: PaymentRequestModel): Boolean =
        when (this) {
            Empty -> true
            is Authorized -> entry.sameBodyAs(request)
            is Published -> entry.sameBodyAs(request)
        }

    fun decide(request: PaymentRequestModel): PaymentLedgerDecision {
        if (!matches(request)) return PaymentLedgerDecision.KeyMismatch
        return when (this) {
            Empty -> PaymentLedgerDecision.NewAuthorization
            is Authorized -> PaymentLedgerDecision.RetryPublish(entry.txnId, approvedAtOf(entry))
            is Published -> PaymentLedgerDecision.AlreadyPublished(entry.txnId, approvedAtOf(entry))
        }
    }

    companion object {
        fun of(entries: List<PaymentLedgerEntryModel>): PaymentLedgerStateModel {
            require(entries.map { it.idempotencyKey }.distinct().size <= 1) {
                "원장 기록은 Idempotency-Key 하나에 속해야 한다"
            }
            val authorized = entries.singleOrNull { it.type == PaymentLedgerEntryType.AUTHORIZED }
            val published = entries.singleOrNull { it.type == PaymentLedgerEntryType.PUBLISHED }
            check(published == null || authorized != null) { "AUTHORIZED 없이 PUBLISHED 가 있다: ${published?.txnId}" }
            return when {
                published != null -> Published(published)
                authorized != null -> Authorized(authorized)
                else -> Empty
            }
        }

        private fun approvedAtOf(entry: PaymentLedgerEntryModel) =
            checkNotNull(entry.approvedAt) { "${entry.type} 기록에 approvedAt 이 없다: ${entry.txnId}" }
    }
}
