package com.gijun.fds.fakepg.infrastructure.persistence.payment

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModel
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryType
import java.time.Instant
import java.time.ZoneOffset
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

object PaymentLedgerTable : Table("payment_ledger") {
    val id = long("id").autoIncrement()
    val idempotencyKey = javaUUID("idempotency_key")
    val entryType = enumerationByName<PaymentLedgerEntryType>("entry_type", 32)

    val txnId = varchar("txn_id", 64).nullable()
    val userId = varchar("user_id", 64)
    val amount = long("amount")
    val currency = char("currency", 3)

    val approvedAt = instant("approved_at").nullable()

    val createdAt = instant("created_at").databaseGenerated()

    override val primaryKey = PrimaryKey(id)

    const val UQ_KEY_ENTRY = "uq_payment_ledger_key_entry"

    const val UQ_KEY_DECISION = "uq_payment_ledger_key_decision"

    const val UQ_TXN_ENTRY = "uq_payment_ledger_txn_entry"

    fun toModel(row: ResultRow): PaymentLedgerEntryModel =
        PaymentLedgerEntryModel(
            idempotencyKey = row[idempotencyKey],
            entryType = row[entryType],
            txnId = row[txnId]?.let(::TxnId),
            userId = UserId(row[userId]),
            money = Money(row[amount], row[currency]),
            approvedAt = row[approvedAt],
        )

    fun assign(
        statement: UpdateBuilder<*>,
        entry: PaymentLedgerEntryModel,
    ) {
        statement[idempotencyKey] = entry.idempotencyKey
        statement[entryType] = entry.entryType
        statement[txnId] = entry.txnId?.value
        statement[userId] = entry.userId.value
        statement[amount] = entry.money.amount
        statement[currency] = entry.money.currency
        statement[approvedAt] = entry.approvedAt
    }
}

private fun Table.instant(name: String): Column<Instant> =
    timestampWithTimeZone(name).transform(wrap = { it.toInstant() }, unwrap = { it.atOffset(ZoneOffset.UTC) })
