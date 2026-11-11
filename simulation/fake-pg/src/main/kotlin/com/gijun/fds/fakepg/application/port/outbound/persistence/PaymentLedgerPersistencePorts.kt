package com.gijun.fds.fakepg.application.port.outbound.persistence

import com.gijun.fds.fakepg.domain.payment.model.PaymentLedgerEntryModel
import java.util.UUID

interface PaymentLedgerQueryPersistencePort {
    suspend fun findByIdempotencyKey(key: UUID): List<PaymentLedgerEntryModel>
}

interface PaymentLedgerCommandPersistencePort {
    suspend fun append(model: PaymentLedgerEntryModel): LedgerAppendResult
}

sealed interface LedgerAppendResult {
    data object Appended : LedgerAppendResult

    data object Conflict : LedgerAppendResult
}
