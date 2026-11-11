package com.gijun.fds.fakepg.domain.payment.model

import com.gijun.fds.contracts.vo.TxnId
import java.time.Instant

sealed interface PaymentLedgerDecision {
    data class AlreadyPublished(
        val txnId: TxnId,
        val approvedAt: Instant,
    ) : PaymentLedgerDecision

    data class RetryPublish(
        val txnId: TxnId,
        val approvedAt: Instant,
    ) : PaymentLedgerDecision

    data object NewAuthorization : PaymentLedgerDecision

    data object KeyMismatch : PaymentLedgerDecision
}
