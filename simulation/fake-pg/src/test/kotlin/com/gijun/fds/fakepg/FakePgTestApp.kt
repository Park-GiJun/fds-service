package com.gijun.fds.fakepg

import com.gijun.fds.fakepg.fault.FaultInjector
import com.gijun.fds.fakepg.ledger.FakePgDatabase
import com.gijun.fds.fakepg.ledger.PaymentLedgerEntry
import com.gijun.fds.fakepg.ledger.PaymentLedgerTable
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.random.Random
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withTimeout
import org.apache.kafka.clients.producer.MockProducer
import org.apache.kafka.common.serialization.StringSerializer
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.r2dbc.selectAll

/** API 테스트 공통: embedded-postgres + MockProducer + 고정 시계로 [fakePgModule]을 띄운다. */
object FakePgTestApp {
    val now: Instant = Instant.parse("2026-10-18T03:00:00Z")
    val clock: Clock = Clock.fixed(now, ZoneOffset.UTC)

    fun autoAckProducer() = MockProducer(true, null, StringSerializer(), StringSerializer())

    fun manualAckProducer() = MockProducer(false, null, StringSerializer(), StringSerializer())

    fun withFakePg(
        producer: MockProducer<String, String>,
        faults: FaultInjector = FaultInjector(Random(1)),
        block: suspend ApplicationTestBuilder.(FakePgDatabase) -> Unit,
    ) {
        testApplication {
            val database = FakePgTestDatabase.migrated()
            try {
                application { fakePgModule(database, producer, clock, faults) }
                block(database)
            } finally {
                database.close()
            }
        }
    }

    /** 원장 전체를 `id` 순서로 읽는다. append-only 확인용. */
    suspend fun FakePgDatabase.ledgerRows(): List<Pair<Long, PaymentLedgerEntry>> =
        transaction {
            PaymentLedgerTable
                .selectAll()
                .orderBy(PaymentLedgerTable.id, SortOrder.ASC)
                .map { it[PaymentLedgerTable.id] to PaymentLedgerTable.toModel(it) }
                .toList()
        }

    suspend fun eventually(condition: suspend () -> Boolean) {
        withTimeout(5_000) { while (!condition()) delay(10) }
    }
}
