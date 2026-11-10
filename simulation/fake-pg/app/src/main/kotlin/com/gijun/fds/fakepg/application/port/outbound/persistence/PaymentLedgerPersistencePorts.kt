package com.gijun.fds.fakepg.application.port.outbound.persistence

import com.gijun.fds.fakepg.domain.payment.model.LedgerEntryModel
import java.util.UUID

interface PaymentLedgerQueryPersistencePort {
    suspend fun findByIdempotencyKey(key: UUID): List<LedgerEntryModel>
}

interface PaymentLedgerCommandPersistencePort {
    suspend fun append(model: LedgerEntryModel): LedgerAppendResult
}

sealed interface LedgerAppendResult {
    data object Appended : LedgerAppendResult

    data object Conflict : LedgerAppendResult
}
