package com.gijun.fds.fakepg.support

import com.gijun.fds.fakepg.infrastructure.persistence.FakePgDatabase
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText

/**
 * fake-pg 테스트용 **진짜 PostgreSQL**. libs/shared 의 `TestDatabase`를 쓰지 않고 fake-pg 테스트에서 직접 띄운다 (ADR-0002).
 *
 * [newSettings]는 사람이 적용하는 것과 같은 `infra/db/fake-pg/V*.sql`을 번호 순으로 적용한 새 database 의 접속 정보다.
 * 마이그레이션 경로는 build.gradle.kts 가 시스템 속성 `fds.migrations`로 넘긴다. 테스트마다 새 database 라 서로 간섭하지 않는다.
 */
object FakePgTestDatabase {
    private const val USER = "postgres"
    private const val POOL_SIZE = 4
    private val VERSION = Regex("""^V(\d+)__.*\.sql$""")
    private val server: EmbeddedPostgres by lazy { EmbeddedPostgres.builder().start() }
    private val sequence = AtomicInteger()

    /** 마이그레이션을 적용한 새 database 에 [FakePgDatabase.connect]로 붙는다. */
    fun connect(): FakePgDatabase = FakePgDatabase.connect(newSettings())

    /** 마이그레이션을 적용한 새 database 의 접속 정보 (기동 모듈에 넘길 때). */
    fun newSettings(): FakePgDatabase.Settings {
        val name = "fakepg_test_${sequence.incrementAndGet()}"
        // 준비 단계만 embedded-postgres 가 주는 JDBC DataSource 를 쓴다 (테스트 클래스패스 한정). 앱은 R2DBC 만 쓴다.
        server.postgresDatabase.connection.use { it.createStatement().execute("CREATE DATABASE $name") }
        server.getDatabase(USER, name).connection.use { connection ->
            migrations().forEach { connection.createStatement().execute(it) }
        }
        return FakePgDatabase.Settings(
            url = "r2dbc:postgresql://localhost:${server.port}/$name",
            username = USER,
            password = USER,
            poolSize = POOL_SIZE,
        )
    }

    private fun migrations(): List<String> {
        val directory = Path.of(checkNotNull(System.getProperty("fds.migrations")) { "시스템 속성 fds.migrations 가 없다" })
        return directory
            .listDirectoryEntries("V*.sql")
            .filter { VERSION.matches(it.name) }
            .sortedBy { checkNotNull(VERSION.find(it.name)).groupValues[1].toInt() }
            .map { it.readText() }
    }
}
