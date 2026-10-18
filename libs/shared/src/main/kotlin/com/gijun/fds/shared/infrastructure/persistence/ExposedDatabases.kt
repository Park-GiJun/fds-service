package com.gijun.fds.shared.infrastructure.persistence

import io.r2dbc.pool.ConnectionPool
import io.r2dbc.pool.ConnectionPoolConfiguration
import io.r2dbc.spi.ConnectionFactories
import io.r2dbc.spi.ConnectionFactory
import io.r2dbc.spi.ConnectionFactoryOptions
import kotlinx.coroutines.runBlocking
import org.jetbrains.exposed.v1.core.vendors.PostgreSQLDialect
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabaseConfig
import org.jetbrains.exposed.v1.r2dbc.transactions.suspendTransaction

/** Exposed R2DBC 연결 (ADR-0006). */
object ExposedDatabases {
    fun pool(
        url: String,
        username: String,
        password: String,
        maxSize: Int,
    ): ConnectionPool {
        val options =
            ConnectionFactoryOptions
                .parse(url)
                .mutate()
                .option(ConnectionFactoryOptions.USER, username)
                .option(ConnectionFactoryOptions.PASSWORD, password)
                .build()
        return ConnectionPool(
            ConnectionPoolConfiguration
                .builder(ConnectionFactories.get(options))
                .initialSize(INITIAL_POOL_SIZE)
                .maxSize(maxSize)
                .build(),
        )
    }

    /**
     * 연결하고 메타데이터를 **기동할 때** 미리 읽는다.
     *
     * - 미리 읽지 않으면 첫 쿼리가 이벤트 루프 위에서 메타데이터를 블로킹으로 읽는다
     * - DB 가 없으면 여기서 실패해 부팅이 멈춘다. 그것이 정상이다
     * - 트랜잭션 재시도는 1회로 고정한다. Exposed 기본(3회)이면 블록 안 도메인 로직이 다시 실행된다
     *
     * 기동 스레드(이벤트 루프가 아님)에서 불리므로 여기의 `runBlocking`은 허용한다.
     */
    fun connect(connectionFactory: ConnectionFactory): R2dbcDatabase =
        R2dbcDatabase
            .connect(
                connectionFactory = connectionFactory,
                databaseConfig =
                    R2dbcDatabaseConfig {
                        explicitDialect = PostgreSQLDialect()
                        defaultMaxAttempts = SINGLE_ATTEMPT
                    },
            ).also(::loadMetadata)

    private fun loadMetadata(database: R2dbcDatabase) {
        runBlocking {
            suspendTransaction(db = database) {
                database.identifierManager
                database.version
            }
        }
    }

    private const val INITIAL_POOL_SIZE = 1
    private const val SINGLE_ATTEMPT = 1
}
