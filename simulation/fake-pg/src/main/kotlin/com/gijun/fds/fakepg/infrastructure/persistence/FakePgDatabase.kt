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

/**
 * fake-pg 의 DB 연결과 트랜잭션 헬퍼. libs/shared 의 `TransactionPort`를 쓰지 않고 앱 안에 작게 둔다 (ADR-0002, SIM001 §8).
 *
 * 트랜잭션은 service 가 [write] / [read]로 연다. Repository 는 열지 않는다.
 * 블록 안에서 다시 부르면 바깥 트랜잭션에 합류하고, 실패하면 롤백한 뒤 예외를 그대로 던진다.
 */
class FakePgDatabase private constructor(
    private val pool: ConnectionPool,
    private val database: R2dbcDatabase,
) : AutoCloseable {
    /** 쓰기 트랜잭션. */
    suspend fun <T> write(block: suspend () -> T): T = suspendTransaction(db = database, readOnly = false) { block() }

    /** 읽기 전용 트랜잭션. */
    suspend fun <T> read(block: suspend () -> T): T = suspendTransaction(db = database, readOnly = true) { block() }

    override fun close() {
        TransactionManager.closeAndUnregister(database)
        pool.dispose()
    }

    /** 접속 정보. 값은 HOCON `fake-pg.db.*`이고, 그 값은 환경변수에서만 온다. */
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

        // 비밀번호가 로그에 찍히지 않게 한다.
        override fun toString(): String = "Settings(url=$url, username=$username, poolSize=$poolSize)"
    }

    companion object {
        private const val R2DBC_POSTGRESQL = "r2dbc:postgresql://"
        private const val INITIAL_POOL_SIZE = 1

        // Exposed 기본(3회)이면 블록 안 로직이 다시 실행된다 (ADR-0006).
        private const val SINGLE_ATTEMPT = 1

        /**
         * 연결하고 메타데이터를 **기동할 때** 미리 읽는다. DB 가 없으면 여기서 실패해 기동이 멈추는 것이 정상이다.
         * 미리 읽지 않으면 첫 쿼리가 요청 처리 중에 메타데이터를 블로킹으로 읽는다.
         *
         * 기동 스레드에서 불리므로 여기의 `runBlocking`은 허용한다.
         */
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
