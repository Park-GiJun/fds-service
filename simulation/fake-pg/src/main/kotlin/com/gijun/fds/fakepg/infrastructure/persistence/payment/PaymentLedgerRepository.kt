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

/**
 * 결제 원장 읽기·추가 (SIM001 §6.1). append-only 라 UPDATE · DELETE 하는 함수를 두지 않는다.
 *
 * 트랜잭션은 열지 않는다. service 가 `FakePgDatabase.write { }` / `read { }` 안에서 부른다.
 */
class PaymentLedgerRepository {
    /** 키의 기록을 추가된 순서대로 돌려준다. 처음 온 키면 빈 목록이다. */
    suspend fun findEntries(idempotencyKey: UUID): List<PaymentLedgerEntryModel> =
        PaymentLedgerTable
            .selectAll()
            .where { PaymentLedgerTable.idempotencyKey eq idempotencyKey }
            .orderBy(PaymentLedgerTable.id, SortOrder.ASC)
            .map(PaymentLedgerTable::toModel)
            .toList()

    /**
     * 기록을 한 줄 추가한다.
     *
     * 같은 키의 동시 요청과 겹쳐 중복 제약에 걸리면 [DuplicateLedgerEntryException]을 던진다.
     * PostgreSQL 은 제약 위반 뒤 그 트랜잭션을 더 쓸 수 없으므로, 받은 쪽은 트랜잭션을 끝내고 새 트랜잭션에서 [findEntries]부터 다시 읽는다.
     */
    suspend fun append(entry: PaymentLedgerEntryModel) {
        try {
            PaymentLedgerTable.insert { PaymentLedgerTable.assign(it, entry) }
        } catch (e: Exception) {
            val constraint = ConstraintViolations.nameOf(e)?.takeIf { it in DUPLICATE_CONSTRAINTS } ?: throw e
            throw DuplicateLedgerEntryException(constraint, entry, e)
        }
    }

    private companion object {
        // 동시 요청이 겹칠 때 걸리는 제약. CHECK 위반은 모델 불변식이 먼저 막으므로 여기에 넣지 않는다 (그대로 던진다).
        val DUPLICATE_CONSTRAINTS =
            setOf(
                PaymentLedgerTable.UQ_KEY_ENTRY,
                PaymentLedgerTable.UQ_KEY_DECISION,
                PaymentLedgerTable.UQ_TXN_ENTRY,
            )
    }
}

/**
 * 같은 기록이 이미 있어 추가하지 못했다. 동시 요청과 겹친 것이라 다시 읽으면 풀린다 (SIM001 §6.1).
 *
 * @property constraintName 막은 제약 이름
 */
class DuplicateLedgerEntryException(
    val constraintName: String,
    entry: PaymentLedgerEntryModel,
    cause: Throwable,
) : RuntimeException("원장 기록이 이미 있다 ($constraintName): ${entry.idempotencyKey} ${entry.entryType}", cause)
