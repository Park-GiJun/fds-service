package com.gijun.fds.fakepg.infrastructure.persistence

import io.r2dbc.pool.ConnectionPool
import io.r2dbc.pool.ConnectionPoolConfiguration
import io.r2dbc.spi.ConnectionFactories
import io.r2dbc.spi.ConnectionFactoryOptions
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.core.vendors.PostgreSQLDialect
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabaseConfig
import org.jetbrains.exposed.v1.r2dbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.r2dbc.transactions.suspendTransaction

class FakePgDatabase private constructor(
    private val pool: ConnectionPool,
    private val database: R2dbcDatabase,
) : AutoCloseable {
    suspend fun <T> write(block: suspend () -> T): T = suspendTransaction(db = database, readOnly = false) { block() }

    suspend fun <T> read(block: suspend () -> T): T = suspendTransaction(db = database, readOnly = true) { block() }

    override fun close() {
        TransactionManager.closeAndUnregister(database)
        pool.dispose()
    }

    data class Settings(
        val url: String,
        val username: String,
        val password: String,
        val poolSize: Int,
    ) {
        init {
            require(url.startsWith(R2DBC_POSTGRESQL)) { "fake-pg.db.url 은 $R2DBC_POSTGRESQL 로 시작해야 한다" }
            require(poolSize > 0) { "fake-pg.db.pool-size 는 1 이상이어야 한다: $poolSize" }
        }

        override fun toString(): String = "Settings(url=$url, username=$username, poolSize=$poolSize)"
    }

    companion object {
        private const val R2DBC_POSTGRESQL = "r2dbc:postgresql://"
        private const val INITIAL_POOL_SIZE = 1

        private const val SINGLE_ATTEMPT = 1

        fun connect(settings: Settings): FakePgDatabase {
            val options =
                ConnectionFactoryOptions
                    .parse(settings.url)
                    .mutate()
                    .option(ConnectionFactoryOptions.USER, settings.username)
                    .option(ConnectionFactoryOptions.PASSWORD, settings.password)
                    .build()
            val pool =
                ConnectionPool(
                    ConnectionPoolConfiguration
                        .builder(ConnectionFactories.get(options))
                        .initialSize(INITIAL_POOL_SIZE)
                        .maxSize(settings.poolSize)
                        .build(),
                )
            val database =
                R2dbcDatabase.connect(
                    connectionFactory = pool,
                    databaseConfig =
                        R2dbcDatabaseConfig {
                            explicitDialect = PostgreSQLDialect()
                            defaultMaxAttempts = SINGLE_ATTEMPT
                        },
                )
            runCatching {
                runBlocking {
                    suspendTransaction(db = database) {
                        database.identifierManager
                        database.version
                    }
                }
            }.onFailure {
                TransactionManager.closeAndUnregister(database)
                pool.dispose()
            }.getOrThrow()
            return FakePgDatabase(pool, database)
        }
    }
}
