package com.gijun.fds.fakepg.domain.payment.model

import com.gijun.fds.fakepg.domain.payment.enums.EntryType

class LedgerState(
    private val entries: List<LedgerEntryModel>,
) {
    init {
        require(entries.map { it.idempotencyKey }.distinct().size <= 1) {
            "ledger entries must share one idempotency key"
        }
    }

    fun decide(request: PaymentRequestModel): LedgerDecision {
        if (entries.isEmpty()) return LedgerDecision.NewAuthorization
        check(entries.none { it.entryType == EntryType.DECLINED }) {
            "fake-pg never declines: ${request.idempotencyKey}"
        }
        if (entries.any { it.userId != request.userId || it.money != request.money }) {
            return LedgerDecision.KeyMismatch
        }
        val authorized =
            checkNotNull(entries.firstOrNull { it.entryType == EntryType.AUTHORIZED }) {
                "ledger has no AUTHORIZED entry: ${request.idempotencyKey}"
            }
        val txnId = checkNotNull(authorized.txnId) { "AUTHORIZED entry has no txnId" }
        val approvedAt = checkNotNull(authorized.approvedAt) { "AUTHORIZED entry has no approvedAt" }
        return if (entries.any { it.entryType == EntryType.PUBLISHED }) {
            LedgerDecision.AlreadyPublished(txnId, approvedAt)
        } else {
            LedgerDecision.RetryPublish(txnId, approvedAt)
        }
    }
}
