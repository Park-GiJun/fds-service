package com.gijun.fds.fakepg

import com.gijun.fds.fakepg.config.FakePgSettings
import com.gijun.fds.fakepg.persistence.FakePgDatabase
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText

/**
 * 테스트용 진짜 PostgreSQL. 사람이 적용하는 것과 같은 `infra/db/fake-pg/V*.sql`을 적용한 새 database 를 테스트마다 만든다.
 * fake-pg 는 FDS 바깥이라 libs/shared 의 TestDatabase 를 쓰지 않는다 (ADR-0002).
 */
object FakePgTestDatabase {
    private const val USER = "postgres"
    private val VERSION = Regex("""^V(\d+)__.*\.sql$""")
    private val server: EmbeddedPostgres by lazy { EmbeddedPostgres.builder().start() }
    private val sequence = AtomicInteger()

    suspend fun migrated(): FakePgDatabase {
        val name = "fakepg_test_${sequence.incrementAndGet()}"
        // 준비 단계만 embedded-postgres 가 주는 JDBC DataSource 를 쓴다 (테스트 클래스패스 한정). 앱은 R2DBC 만 쓴다.
        server.postgresDatabase.connection.use { it.createStatement().execute("CREATE DATABASE $name") }
        server.getDatabase(USER, name).connection.use { connection ->
            migrations().forEach { sql -> connection.createStatement().execute(sql) }
        }
        return FakePgDatabase.connect(
            FakePgSettings.DbSettings(
                url = "r2dbc:postgresql://localhost:${server.port}/$name",
                username = USER,
                password = USER,
                poolSize = 4,
            ),
        )
    }

    private fun migrations(): List<String> {
        val directory =
            Path.of(requireNotNull(System.getProperty("fds.migrations")) { "fds.migrations 시스템 프로퍼티가 없다 (build.gradle.kts)" })
        return directory
            .listDirectoryEntries("V*.sql")
            .filter { VERSION.matches(it.name) }
            .sortedBy { checkNotNull(VERSION.find(it.name)) { "마이그레이션 파일 이름이 V<번호>__ 형식이 아니다" }.groupValues[1].toInt() }
            .map { it.readText() }
    }
}
