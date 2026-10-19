package com.gijun.fds.fakepg.ledger

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.fakepg.FakePgTestDatabase
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class PaymentLedgerTableTest :
    FunSpec({
        val clock = Clock.fixed(Instant.parse("2026-10-18T03:00:00.123Z"), ZoneOffset.UTC)
        val authorized =
            PaymentLedgerEntry(
                idempotencyKey = UUID.fromString("0192f0c4-7a1e-7000-8000-00000000000a"),
                entryType = PaymentLedgerEntryType.AUTHORIZED,
                txnId = TxnId("pg_01JAH7Q4ZK3V9X2M5N8P6R1T0W"),
                userId = UserId("u_000123"),
                money = Money.krw(25_000),
                approvedAt = Instant.parse("2026-07-20T01:02:03.456Z"),
            )
        val declined = authorized.copy(entryType = PaymentLedgerEntryType.DECLINED, txnId = null, approvedAt = null)

        test("추가한 기록을 그대로 다시 읽고, 같은 키의 기록은 추가한 순서로 나온다") {
            FakePgTestDatabase.migrated().use { database ->
                val ledger = PaymentLedger(database, clock)
                val published = authorized.copy(entryType = PaymentLedgerEntryType.PUBLISHED)
                ledger.appendEntry(authorized)
                ledger.appendEntry(published)

                val history = ledger.findHistory(authorized.idempotencyKey)

                history.entries shouldBe listOf(authorized, published)
                history.published shouldBe published
            }
        }

        test("거절 기록은 txnId 와 approvedAt 없이 왕복한다") {
            FakePgTestDatabase.migrated().use { database ->
                val ledger = PaymentLedger(database, clock)
                ledger.appendEntry(declined)

                ledger.findHistory(declined.idempotencyKey).entries shouldBe listOf(declined)
            }
        }

        test("없는 키는 빈 기록이다") {
            FakePgTestDatabase.migrated().use { database ->
                PaymentLedger(database, clock).findHistory(UUID.randomUUID()).entries shouldBe emptyList()
            }
        }

        test("같은 키에 같은 기록 종류를 두 번 추가하면 uq_payment_ledger_key_entry 위반이다") {
            FakePgTestDatabase.migrated().use { database ->
                val ledger = PaymentLedger(database, clock)
                ledger.appendEntry(authorized)

                val conflict =
                    shouldThrow<PaymentLedgerConflictException> {
                        ledger.appendEntry(authorized.copy(txnId = TxnId("pg_OTHER")))
                    }

                conflict.constraintName shouldBe PaymentLedgerTable.UQ_KEY_ENTRY
                ledger.findHistory(authorized.idempotencyKey).entries shouldBe listOf(authorized)
            }
        }

        test("같은 키에 AUTHORIZED 와 DECLINED 를 함께 두면 uq_payment_ledger_key_decision 위반이다") {
            FakePgTestDatabase.migrated().use { database ->
                val ledger = PaymentLedger(database, clock)
                ledger.appendEntry(authorized)

                val conflict = shouldThrow<PaymentLedgerConflictException> { ledger.appendEntry(declined) }

                conflict.constraintName shouldBe PaymentLedgerTable.UQ_KEY_DECISION
            }
        }

        test("다른 키가 같은 txnId 로 같은 기록을 남기면 uq_payment_ledger_txn_entry 위반이다") {
            FakePgTestDatabase.migrated().use { database ->
                val ledger = PaymentLedger(database, clock)
                ledger.appendEntry(authorized)

                val conflict =
                    shouldThrow<PaymentLedgerConflictException> {
                        ledger.appendEntry(authorized.copy(idempotencyKey = UUID.randomUUID()))
                    }

                conflict.constraintName shouldBe PaymentLedgerTable.UQ_TXN_ENTRY
            }
        }

        test("UNIQUE 가 아닌 제약 위반은 경합으로 바꾸지 않는다") {
            FakePgTestDatabase.migrated().use { database ->
                val ledger = PaymentLedger(database, clock)

                // chk_payment_ledger_txn_id: AUTHORIZED 인데 txnId 가 없다
                val failure = shouldThrow<Exception> { ledger.appendEntry(authorized.copy(txnId = null)) }

                (failure is PaymentLedgerConflictException) shouldBe false
                ConstraintViolations.nameOf(failure) shouldBe "chk_payment_ledger_txn_id"
            }
        }
    })
