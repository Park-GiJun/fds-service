package com.gijun.fds.fakepg.domain.payment.model

import com.gijun.fds.contracts.vo.TxnId
import java.time.Instant

sealed interface LedgerDecision {
    data class AlreadyPublished(
        val txnId: TxnId,
        val approvedAt: Instant,
    ) : LedgerDecision

    data class RetryPublish(
        val txnId: TxnId,
        val approvedAt: Instant,
    ) : LedgerDecision

    data object NewAuthorization : LedgerDecision

    data object KeyMismatch : LedgerDecision
}
