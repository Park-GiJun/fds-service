package com.gijun.fds.fakepg.persistence

import com.gijun.fds.fakepg.config.FakePgSettings
import io.r2dbc.pool.ConnectionPool
import io.r2dbc.pool.ConnectionPoolConfiguration
import io.r2dbc.spi.ConnectionFactories
import io.r2dbc.spi.ConnectionFactoryOptions
import org.jetbrains.exposed.v1.core.vendors.PostgreSQLDialect
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabaseConfig
import org.jetbrains.exposed.v1.r2dbc.transactions.TransactionManager
import org.jetbrains.exposed.v1.r2dbc.transactions.suspendTransaction

/**
 * fake-pg 의 DB 연결과 트랜잭션. libs/shared 의 TransactionPort 를 쓰지 않고 여기 작게 둔다 (ADR-0002).
 *
 * 트랜잭션 재시도는 1회로 고정한다. 블록 안 로직이 다시 실행되면 안 되기 때문이다 (ADR-0006).
 */
class FakePgDatabase private constructor(
    private val pool: ConnectionPool,
    private val database: R2dbcDatabase,
) : AutoCloseable {
    suspend fun <T> transaction(block: suspend () -> T): T = suspendTransaction(db = database) { block() }

    override fun close() {
        TransactionManager.closeAndUnregister(database)
        pool.dispose()
    }

    companion object {
        /** 기동할 때 연결하고 메타데이터를 미리 읽는다. DB 가 없으면 기동이 실패하는 것이 정상이다 (ADR-0006). */
        suspend fun connect(settings: FakePgSettings.DbSettings): FakePgDatabase {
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
                        .initialSize(1)
                        .maxSize(settings.poolSize)
                        .build(),
                )
            val database =
                R2dbcDatabase.connect(
                    connectionFactory = pool,
                    databaseConfig =
                        R2dbcDatabaseConfig {
                            explicitDialect = PostgreSQLDialect()
                            defaultMaxAttempts = 1
                        },
                )
            suspendTransaction(db = database) {
                database.identifierManager
                database.version
            }
            return FakePgDatabase(pool, database)
        }
    }
}
