package com.gijun.fds.fakepg.support

import com.gijun.fds.fakepg.infrastructure.persistence.FakePgDatabase
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.readText

object FakePgTestDatabase {
    private const val USER = "postgres"
    private const val POOL_SIZE = 4
    private val VERSION = Regex("""^V(\d+)__.*\.sql$""")
    private val server: EmbeddedPostgres by lazy { EmbeddedPostgres.builder().start() }
    private val sequence = AtomicInteger()

    fun connect(): FakePgDatabase = FakePgDatabase.connect(newSettings())

    fun newSettings(): FakePgDatabase.Settings {
        val name = "fakepg_test_${sequence.incrementAndGet()}"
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
