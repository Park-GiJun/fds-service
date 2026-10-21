package com.gijun.fds.fakepg.infrastructure.persistence.payment

import com.gijun.fds.fakepg.payment.domain.PaymentLedgerEntryType
import java.time.Instant
import java.time.ZoneOffset
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.java.javaUUID
import org.jetbrains.exposed.v1.javatime.timestampWithTimeZone

/**
 * 결제 원장 (SIM001 §6.1). `infra/db/fake-pg/V1__payment_ledger.sql`과 컬럼 이름·타입을 맞춘다.
 * append-only 라 UPDATE · DELETE 하는 코드를 두지 않는다.
 */
object PaymentLedgerTable : Table("payment_ledger") {
    val id = long("id").autoIncrement()
    val idempotencyKey = javaUUID("idempotency_key")
    val entryType = enumerationByName<PaymentLedgerEntryType>("entry_type", 32)

    // DECLINED 이면 NULL (chk_payment_ledger_txn_id)
    val txnId = varchar("txn_id", 64).nullable()
    val userId = varchar("user_id", 64)
    val amount = long("amount")
    val currency = char("currency", 3)

    // AUTHORIZED · PUBLISHED 일 때만
    val approvedAt = instant("approved_at").nullable()

    // DB 의 DEFAULT now() 가 채운다. INSERT 에 넣지 않는다.
    val createdAt = instant("created_at").databaseGenerated()

    override val primaryKey = PrimaryKey(id)

    // 동시 요청으로 기록 추가가 겹치면 이 제약들이 막는다. 실패한 쪽은 제약 이름으로 판별해 처음부터 다시 읽는다.

    /** 키당 기록 종류 하나 (같은 기록을 두 번 추가하지 못한다). */
    const val UQ_KEY_ENTRY = "uq_payment_ledger_key_entry"

    /** 키당 판정 하나 (AUTHORIZED 와 DECLINED 가 함께 있을 수 없다). */
    const val UQ_KEY_DECISION = "uq_payment_ledger_key_decision"

    /** txnId 당 기록 종류 하나. */
    const val UQ_TXN_ENTRY = "uq_payment_ledger_txn_entry"
}

// TIMESTAMPTZ 를 UTC Instant 로 다룬다 (CLAUDE.md 도메인 값 규칙). shared 의 instant() 는 쓸 수 없어 여기 둔다 (ADR-0002).
private fun Table.instant(name: String): Column<Instant> =
    timestampWithTimeZone(name).transform(wrap = { it.toInstant() }, unwrap = { it.atOffset(ZoneOffset.UTC) })
