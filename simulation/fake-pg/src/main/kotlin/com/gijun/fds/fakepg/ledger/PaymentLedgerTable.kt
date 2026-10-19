package com.gijun.fds.fakepg.ledger

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import java.time.Instant
import java.time.ZoneOffset
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.core.statements.UpdateBuilder
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

/** `infra/db/fake-pg/V1__payment_ledger.sql`과 컬럼 이름·순서를 맞춘다. append-only 라 UPDATE 하는 코드를 두지 않는다. */
object PaymentLedgerTable : Table("payment_ledger") {
    val id = long("id").autoIncrement()
    val idempotencyKey = javaUUID("idempotency_key")
    val entryType = enumerationByName("entry_type", 32, PaymentLedgerEntryType::class)
    val txnId = varchar("txn_id", 64).nullable()
    val userId = varchar("user_id", 64)
    val amount = long("amount")
    val currency = char("currency", 3)
    val approvedAt = instant("approved_at").nullable()
    val createdAt = instant("created_at")

    override val primaryKey = PrimaryKey(id)

    /** 키당 기록 종류 하나 (같은 기록을 두 번 추가하지 못한다). */
    const val UQ_KEY_ENTRY = "uq_payment_ledger_key_entry"

    /** 키당 판정 하나 (AUTHORIZED 와 DECLINED 가 함께 있을 수 없다). */
    const val UQ_KEY_DECISION = "uq_payment_ledger_key_decision"

    /** txnId 당 기록 종류 하나. */
    const val UQ_TXN_ENTRY = "uq_payment_ledger_txn_entry"

    val uniqueConstraints: Set<String> = setOf(UQ_KEY_ENTRY, UQ_KEY_DECISION, UQ_TXN_ENTRY)

    fun toModel(row: ResultRow): PaymentLedgerEntry =
        PaymentLedgerEntry(
            idempotencyKey = row[idempotencyKey],
            entryType = row[entryType],
            txnId = row[txnId]?.let(::TxnId),
            userId = UserId(row[userId]),
            money = Money(row[amount], row[currency]),
            approvedAt = row[approvedAt],
        )

    fun assign(
        statement: UpdateBuilder<*>,
        entry: PaymentLedgerEntry,
        createdAt: Instant,
    ) {
        statement[idempotencyKey] = entry.idempotencyKey
        statement[entryType] = entry.entryType
        statement[txnId] = entry.txnId?.value
        statement[userId] = entry.userId.value
        statement[amount] = entry.money.amount
        statement[currency] = entry.money.currency
        statement[approvedAt] = entry.approvedAt
        statement[this.createdAt] = createdAt
    }
}

// TIMESTAMPTZ 를 Instant 로 다룬다 (시각은 UTC Instant, CLAUDE.md 도메인 값 규칙).
private fun Table.instant(name: String): Column<Instant> =
    timestampWithTimeZone(name).transform(wrap = { it.toInstant() }, unwrap = { it.atOffset(ZoneOffset.UTC) })
