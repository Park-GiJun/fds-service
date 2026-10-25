package com.gijun.fds.shared.infrastructure.persistence

import com.gijun.fds.shared.application.port.outbound.TransactionPort
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.transactions.suspendTransaction

class ExposedTransactionAdapter(
    private val database: R2dbcDatabase,
) : TransactionPort {
    override suspend fun <T> write(block: suspend () -> T): T = suspendTransaction(db = database, readOnly = false) { block() }

    override suspend fun <T> read(block: suspend () -> T): T = suspendTransaction(db = database, readOnly = true) { block() }
}
