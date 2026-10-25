package com.gijun.fds.fakepg.infrastructure.persistence.payment

import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModel
import com.gijun.fds.fakepg.infrastructure.persistence.ConstraintViolations
import java.util.UUID
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.insert
import org.jetbrains.exposed.v1.r2dbc.selectAll

class PaymentLedgerRepository {
    suspend fun findEntries(idempotencyKey: UUID): List<PaymentLedgerEntryModel> =
        PaymentLedgerTable
            .selectAll()
            .where { PaymentLedgerTable.idempotencyKey eq idempotencyKey }
            .orderBy(PaymentLedgerTable.id, SortOrder.ASC)
            .map(PaymentLedgerTable::toModel)
            .toList()

    suspend fun append(entry: PaymentLedgerEntryModel) {
        try {
            PaymentLedgerTable.insert { PaymentLedgerTable.assign(it, entry) }
        } catch (e: Exception) {
            val constraint = ConstraintViolations.nameOf(e)?.takeIf { it in DUPLICATE_CONSTRAINTS } ?: throw e
            throw DuplicateLedgerEntryException(constraint, entry, e)
        }
    }

    private companion object {
        val DUPLICATE_CONSTRAINTS =
            setOf(
                PaymentLedgerTable.UQ_KEY_ENTRY,
                PaymentLedgerTable.UQ_KEY_DECISION,
                PaymentLedgerTable.UQ_TXN_ENTRY,
            )
    }
}

class DuplicateLedgerEntryException(
    val constraintName: String,
    entry: PaymentLedgerEntryModel,
    cause: Throwable,
) : RuntimeException("원장 기록이 이미 있다 ($constraintName): ${entry.idempotencyKey} ${entry.entryType}", cause)
