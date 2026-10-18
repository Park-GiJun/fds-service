package com.gijun.fds.fakepg.persistence

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.fakepg.payment.PaymentRecord
import com.gijun.fds.fakepg.payment.PaymentStatus
import java.time.Instant
import java.time.ZoneOffset
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

/** `infra/db/fake-pg/V1__payment.sql`과 컬럼 이름·순서를 맞춘다. */
object PaymentTable : Table("payment") {
    val id = long("id").autoIncrement()
    val idempotencyKey = javaUUID("idempotency_key")
    val txnId = varchar("txn_id", 64)
    val userId = varchar("user_id", 64)
    val amount = long("amount")
    val currency = char("currency", 3)
    val approvedAt = instant("approved_at").nullable()
    val status = enumerationByName("status", 32, PaymentStatus::class)
    val createdAt = instant("created_at")
    val modifiedAt = instant("modified_at")

    override val primaryKey = PrimaryKey(id)

    fun toModel(row: ResultRow): PaymentRecord =
        PaymentRecord(
            idempotencyKey = row[idempotencyKey],
            txnId = TxnId(row[txnId]),
            userId = UserId(row[userId]),
            money = Money(row[amount], row[currency]),
            approvedAt = row[approvedAt],
            status = row[status],
        )

    fun assign(
        statement: UpdateBuilder<*>,
        record: PaymentRecord,
        now: Instant,
    ) {
        statement[idempotencyKey] = record.idempotencyKey
        statement[txnId] = record.txnId.value
        statement[userId] = record.userId.value
        statement[amount] = record.money.amount
        statement[currency] = record.money.currency
        statement[approvedAt] = record.approvedAt
        statement[status] = record.status
        statement[createdAt] = now
        statement[modifiedAt] = now
    }
}

// TIMESTAMPTZ 를 Instant 로 다룬다 (시각은 UTC Instant, CLAUDE.md 도메인 값 규칙).
private fun Table.instant(name: String): Column<Instant> =
    timestampWithTimeZone(name).transform(wrap = { it.toInstant() }, unwrap = { it.atOffset(ZoneOffset.UTC) })
