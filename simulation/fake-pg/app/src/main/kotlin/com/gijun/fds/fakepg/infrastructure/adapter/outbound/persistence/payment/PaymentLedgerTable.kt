package com.gijun.fds.fakepg.infrastructure.adapter.outbound.persistence.payment

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.fakepg.domain.payment.enums.EntryType
import com.gijun.fds.fakepg.domain.payment.model.LedgerEntryModel
import com.gijun.fds.shared.infrastructure.persistence.instant
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder

object PaymentLedgerTable : Table("payment_ledger") {
    val id = long("id").autoIncrement()
    val idempotencyKey = javaUUID("idempotency_key")
    val entryType = enumerationByName<EntryType>("entry_type", 32)
    val txnId = varchar("txn_id", 64).nullable()
    val userId = varchar("user_id", 64)
    val amount = long("amount")
    val currency = char("currency", 3)
    val approvedAt = instant("approved_at").nullable()
    val createdAt = instant("created_at").databaseGenerated()

    override val primaryKey = PrimaryKey(id)

    fun toModel(row: ResultRow): LedgerEntryModel =
        LedgerEntryModel(
            idempotencyKey = row[idempotencyKey],
            entryType = row[entryType],
            txnId = row[txnId]?.let(::TxnId),
            userId = UserId(row[userId]),
            money = Money(row[amount], row[currency]),
            approvedAt = row[approvedAt],
        )

    fun assign(
        statement: UpdateBuilder<*>,
        model: LedgerEntryModel,
    ) {
        statement[idempotencyKey] = model.idempotencyKey
        statement[entryType] = model.entryType
        statement[txnId] = model.txnId?.value
        statement[userId] = model.userId.value
        statement[amount] = model.money.amount
        statement[currency] = model.money.currency
        statement[approvedAt] = model.approvedAt
    }
}
