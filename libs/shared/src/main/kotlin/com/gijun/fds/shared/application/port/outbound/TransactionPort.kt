package com.gijun.fds.shared.application.port.outbound

interface TransactionPort {
    suspend fun <T> write(block: suspend () -> T): T

    suspend fun <T> read(block: suspend () -> T): T
}
