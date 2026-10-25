package com.gijun.fds.shared.testing

import com.gijun.fds.shared.application.port.outbound.TransactionPort
import com.gijun.fds.shared.infrastructure.persistence.ExposedDatabases
import com.gijun.fds.shared.infrastructure.persistence.ExposedTransactionAdapter
import io.r2dbc.pool.ConnectionPool
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.transactions.TransactionManager

class TestDatabase private constructor(
    private val pool: ConnectionPool,
    val database: R2dbcDatabase,
) : AutoCloseable {
    val transactions: TransactionPort = ExposedTransactionAdapter(database)

    override fun close() {
        TransactionManager.closeAndUnregister(database)
        pool.dispose()
    }

    companion object {
        private const val USER = "postgres"
        private const val POOL_SIZE = 4
        private val VERSION = Regex("""^V(\d+)__.*\.sql$""")
        private val server: EmbeddedPostgres by lazy { EmbeddedPostgres.builder().start() }
        private val sequence = AtomicInteger()

        fun migrated(service: String): TestDatabase = create(migrationsOf(service))

        fun withSchema(vararg statements: String): TestDatabase = create(statements.toList())

        private fun create(statements: List<String>): TestDatabase {
            val name = "test_${sequence.incrementAndGet()}"
            server.postgresDatabase.connection.use { it.createStatement().execute("CREATE DATABASE $name") }
            server.getDatabase(USER, name).connection.use { connection ->
                statements.forEach { connection.createStatement().execute(it) }
            }
            val pool = ExposedDatabases.pool("r2dbc:postgresql://localhost:${server.port}/$name", USER, USER, POOL_SIZE)
            return TestDatabase(pool, ExposedDatabases.connect(pool))
        }

        private fun migrationsOf(service: String): List<String> =
            migrationDirectory(service)
                .listDirectoryEntries("V*.sql")
                .filter { VERSION.matches(it.name) }
                .sortedBy { checkNotNull(VERSION.find(it.name)) { "V<번호>__ 형식이 아니다: ${it.name}" }.groupValues[1].toInt() }
                .map { it.readText() }

        private fun migrationDirectory(service: String): Path =
            generateSequence(Path.of("").toAbsolutePath()) { it.parent }
                .map { it.resolve("infra").resolve("db").resolve(service) }
                .firstOrNull { it.isDirectory() }
                ?: error("infra/db/$service 를 찾지 못했다")
    }
}
