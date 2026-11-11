package com.gijun.fds.fakepg.infrastructure.adapter.outbound.persistence.payment

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.fakepg.domain.payment.enums.PaymentLedgerEntryType
import com.gijun.fds.fakepg.domain.payment.model.PaymentLedgerEntryModel
import com.gijun.fds.shared.infrastructure.persistence.instant
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder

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

    fun toModel(row: ResultRow): PaymentLedgerEntryModel =
        PaymentLedgerEntryModel(
            idempotencyKey = row[idempotencyKey],
            type = row[entryType],
            txnId = TxnId(checkNotNull(row[txnId]) { "txn_id 가 없는 원장 기록이다: ${row[id]}" }),
            userId = UserId(row[userId]),
            money = Money(row[amount], row[currency]),
            approvedAt = row[approvedAt],
        )

    fun assign(
        statement: UpdateBuilder<*>,
        model: PaymentLedgerEntryModel,
    ) {
        statement[idempotencyKey] = model.idempotencyKey
        statement[entryType] = model.type
        statement[txnId] = model.txnId.value
        statement[userId] = model.userId.value
        statement[amount] = model.money.amount
        statement[currency] = model.money.currency
        statement[approvedAt] = model.approvedAt
    }
}
