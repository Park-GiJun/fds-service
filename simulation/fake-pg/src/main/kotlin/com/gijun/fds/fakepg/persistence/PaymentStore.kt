package com.gijun.fds.fakepg.persistence

import com.gijun.fds.fakepg.payment.PaymentRecord
import com.gijun.fds.fakepg.payment.PaymentStatus
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.flow.singleOrNull
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.insertIgnore
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.jetbrains.exposed.v1.r2dbc.update

/** `payment` 표 접근. 트랜잭션은 열지 않는다 — 호출하는 쪽([FakePgDatabase.transaction])이 연다. */
class PaymentStore(
    val database: FakePgDatabase,
) {
    suspend fun findByIdempotencyKey(key: UUID): PaymentRecord? =
        PaymentTable
            .selectAll()
            .where { PaymentTable.idempotencyKey eq key }
            .singleOrNull()
            ?.let(PaymentTable::toModel)

    /** 같은 키가 이미 있으면 아무것도 하지 않는다 (동시 요청이 경쟁해도 행은 하나). */
    suspend fun insertIfAbsent(
        record: PaymentRecord,
        now: Instant,
    ) {
        PaymentTable.insertIgnore { PaymentTable.assign(it, record, now) }
    }

    suspend fun updateStatus(
        key: UUID,
        status: PaymentStatus,
        now: Instant,
    ) {
        PaymentTable.update({ PaymentTable.idempotencyKey eq key }) {
            it[PaymentTable.status] = status
            it[PaymentTable.modifiedAt] = now
        }
    }
}
