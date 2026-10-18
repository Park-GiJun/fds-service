package com.gijun.fds.shared.infrastructure.persistence

import com.gijun.fds.shared.application.port.outbound.TransactionPort
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.transactions.suspendTransaction

/** [TransactionPort]의 Exposed 구현. `@Transactional`은 R2DBC 경로에서 효과가 없어서 쓰지 않는다 (ADR-0006). */
class ExposedTransactionAdapter(
    private val database: R2dbcDatabase,
) : TransactionPort {
    override suspend fun <T> write(block: suspend () -> T): T = suspendTransaction(db = database, readOnly = false) { block() }

    override suspend fun <T> read(block: suspend () -> T): T = suspendTransaction(db = database, readOnly = true) { block() }
}
