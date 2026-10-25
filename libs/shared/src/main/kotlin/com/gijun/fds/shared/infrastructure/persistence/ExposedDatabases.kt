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
