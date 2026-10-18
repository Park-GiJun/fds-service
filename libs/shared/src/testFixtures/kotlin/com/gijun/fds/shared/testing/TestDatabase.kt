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

/**
 * 표 정의와 쿼리를 **진짜 PostgreSQL** 로 테스트한다 (ADR-0006). Docker 가 필요 없다.
 *
 * `migrated("detection-service")`는 사람이 적용하는 것과 같은 `infra/db/detection-service/V*.sql`을 번호 순으로 적용한
 * 새 database 를 만든다. 테스트마다 새 database 라 서로 간섭하지 않는다.
 */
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

        /** `infra/db/<service>/V*.sql`을 적용한 새 database. */
        fun migrated(service: String): TestDatabase = create(migrationsOf(service))

        /** 마이그레이션 없이 주어진 SQL 만 적용한 새 database (shared 자체 테스트용). */
        fun withSchema(vararg statements: String): TestDatabase = create(statements.toList())

        private fun create(statements: List<String>): TestDatabase {
            val name = "test_${sequence.incrementAndGet()}"
            // 준비 단계만 embedded-postgres 가 주는 JDBC DataSource 를 쓴다 (테스트 클래스패스 한정). 앱은 R2DBC 만 쓴다.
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

        // 테스트 작업 디렉터리(모듈)에서 위로 올라가며 infra/db/<service>를 찾는다.
        private fun migrationDirectory(service: String): Path =
            generateSequence(Path.of("").toAbsolutePath()) { it.parent }
                .map { it.resolve("infra").resolve("db").resolve(service) }
                .firstOrNull { it.isDirectory() }
                ?: error("infra/db/$service 를 찾지 못했다")
    }
}
