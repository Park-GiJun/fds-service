package com.gijun.fds.fakepg.ledger

import java.time.Clock
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.insert
import org.jetbrains.exposed.v1.r2dbc.selectAll

/**
 * 결제 원장 접근 (SIM001 §6.1). 조회와 추가만 있다 — UPDATE · DELETE 는 없다.
 *
 * 연산 하나가 문장 하나라서 연산마다 트랜잭션을 연다. 추가가 UNIQUE 위반으로 실패하면 PostgreSQL 트랜잭션이 깨지므로,
 * 위반은 트랜잭션 **밖에서** 제약 이름으로 판별해 [PaymentLedgerConflictException]으로 바꾼다.
 */
class PaymentLedger(
    private val database: FakePgDatabase,
    private val clock: Clock,
) {
    suspend fun findHistory(idempotencyKey: UUID): PaymentLedgerHistory =
        database.transaction {
            PaymentLedgerTable
                .selectAll()
                .where { PaymentLedgerTable.idempotencyKey eq idempotencyKey }
                .orderBy(PaymentLedgerTable.id, SortOrder.ASC)
                .map(PaymentLedgerTable::toModel)
                .toList()
                .let(::PaymentLedgerHistory)
        }

    /** 기록을 추가한다. 같은 키 · 기록이 이미 있거나 판정이 겹치면 [PaymentLedgerConflictException]. */
    suspend fun appendEntry(entry: PaymentLedgerEntry) {
        try {
            database.transaction {
                PaymentLedgerTable.insert { PaymentLedgerTable.assign(it, entry, createdAt = clock.instant()) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val constraint = ConstraintViolations.nameOf(e)
            if (constraint in PaymentLedgerTable.uniqueConstraints) {
                throw PaymentLedgerConflictException(checkNotNull(constraint) { "uniqueConstraints 에 null 은 없다" }, e)
            }
            throw e
        }
    }
}

/** 같은 키로 동시에 온 요청이 먼저 기록했다. 호출한 쪽은 원장을 다시 읽는다 (SIM001 §6.1). */
class PaymentLedgerConflictException(
    val constraintName: String,
    cause: Throwable,
) : RuntimeException("원장 기록이 겹쳤다 constraint=$constraintName", cause)
