package com.gijun.fds.fakepg.persistence

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.fakepg.FakePgTestDatabase
import com.gijun.fds.fakepg.payment.PaymentRecord
import com.gijun.fds.fakepg.payment.PaymentStatus
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.time.Instant
import java.util.UUID

class PaymentTableTest :
    FunSpec({
        val now = Instant.parse("2026-10-18T03:00:00.123Z")
        val record =
            PaymentRecord(
                idempotencyKey = UUID.fromString("0192f0c4-7a1e-7000-8000-00000000000a"),
                txnId = TxnId("pg_01JAH7Q4ZK3V9X2M5N8P6R1T0W"),
                userId = UserId("u_000123"),
                money = Money.krw(25_000),
                approvedAt = Instant.parse("2026-07-20T01:02:03.456Z"),
                status = PaymentStatus.PENDING,
            )

        test("저장한 결제를 그대로 다시 읽는다") {
            FakePgTestDatabase.migrated().use { database ->
                val store = PaymentStore(database)
                database.transaction { store.insertIfAbsent(record, now) }

                database.transaction { store.findByIdempotencyKey(record.idempotencyKey) } shouldBe record
            }
        }

        test("같은 Idempotency-Key 를 다시 넣으면 처음 행이 남는다") {
            FakePgTestDatabase.migrated().use { database ->
                val store = PaymentStore(database)
                database.transaction {
                    store.insertIfAbsent(record, now)
                    store.insertIfAbsent(record.copy(txnId = TxnId("pg_OTHER")), now)
                }

                database.transaction { store.findByIdempotencyKey(record.idempotencyKey) }?.txnId shouldBe record.txnId
            }
        }

        test("상태를 PUBLISHED 로 바꾼다") {
            FakePgTestDatabase.migrated().use { database ->
                val store = PaymentStore(database)
                database.transaction {
                    store.insertIfAbsent(record, now)
                    store.updateStatus(record.idempotencyKey, PaymentStatus.PUBLISHED, now)
                }

                database.transaction { store.findByIdempotencyKey(record.idempotencyKey) }?.status shouldBe PaymentStatus.PUBLISHED
            }
        }
    })
