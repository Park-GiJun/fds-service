package com.gijun.fds.fakepg.infrastructure.adapter.outbound.persistence.payment

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.fakepg.application.port.outbound.persistence.LedgerAppendResult
import com.gijun.fds.fakepg.domain.payment.enums.PaymentLedgerEntryType
import com.gijun.fds.fakepg.domain.payment.model.PaymentFixtures
import com.gijun.fds.fakepg.domain.payment.model.PaymentLedgerEntryModel
import com.gijun.fds.shared.infrastructure.persistence.ConstraintViolations
import com.gijun.fds.shared.testing.TestDatabase
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import java.util.UUID

class PaymentLedgerTableTest :
    FunSpec({
        val db = TestDatabase.migrated("fake-pg")
        afterSpec { db.close() }

        val query = PaymentLedgerQueryPersistencePortAdapter()
        val command = PaymentLedgerCommandPersistencePortAdapter()

        suspend fun append(model: PaymentLedgerEntryModel) = db.transactions.write { command.append(model) }

        test("AUTHORIZED 와 PUBLISHED 를 추가하면 키로 조회한 기록이 모델과 같다") {
            val key = PaymentFixtures.IDEMPOTENCY_KEY
            val authorized = PaymentFixtures.authorized()
            val published = PaymentFixtures.published()

            append(authorized) shouldBe LedgerAppendResult.Appended
            append(published) shouldBe LedgerAppendResult.Appended

            db.transactions.read { query.findByIdempotencyKey(key) } shouldContainExactlyInAnyOrder listOf(authorized, published)
            db.transactions.read { query.findByIdempotencyKey(PaymentFixtures.OTHER_IDEMPOTENCY_KEY) } shouldBe emptyList()
        }

        context("UNIQUE 경합은 예외가 아니라 Conflict 다") {
            test("같은 키 AUTHORIZED 두 번 (uq_payment_ledger_key_entry · uq_payment_ledger_key_decision)") {
                val first =
                    PaymentFixtures.entry(
                        PaymentLedgerEntryType.AUTHORIZED,
                        idempotencyKey = newKey(),
                        txnId = TxnId("pg_key_auth_1"),
                    )

                append(first) shouldBe LedgerAppendResult.Appended
                append(first.copy(txnId = TxnId("pg_key_auth_2"))) shouldBe LedgerAppendResult.Conflict
            }

            test("같은 키 PUBLISHED 두 번 (uq_payment_ledger_key_entry)") {
                val authorized =
                    PaymentFixtures.entry(
                        PaymentLedgerEntryType.AUTHORIZED,
                        idempotencyKey = newKey(),
                        txnId = TxnId("pg_key_pub"),
                    )

                append(authorized) shouldBe LedgerAppendResult.Appended
                append(authorized.published()) shouldBe LedgerAppendResult.Appended
                append(authorized.published()) shouldBe LedgerAppendResult.Conflict
            }

            test("다른 키끼리 같은 txnId (uq_payment_ledger_txn_entry)") {
                val txnId = TxnId("pg_txn_dup")

                append(PaymentFixtures.entry(PaymentLedgerEntryType.AUTHORIZED, idempotencyKey = newKey(), txnId = txnId)) shouldBe
                    LedgerAppendResult.Appended
                append(PaymentFixtures.entry(PaymentLedgerEntryType.AUTHORIZED, idempotencyKey = newKey(), txnId = txnId)) shouldBe
                    LedgerAppendResult.Conflict
            }
        }

        test("Conflict 뒤에도 같은 write 가 커밋되고 다음 트랜잭션이 동작한다") {
            val authorized =
                PaymentFixtures.entry(
                    PaymentLedgerEntryType.AUTHORIZED,
                    idempotencyKey = newKey(),
                    txnId = TxnId("pg_after_conflict"),
                )
            append(authorized)

            val results =
                db.transactions.write {
                    listOf(command.append(authorized), command.append(authorized.published()))
                }

            results shouldBe listOf(LedgerAppendResult.Conflict, LedgerAppendResult.Appended)
            db.transactions.read { query.findByIdempotencyKey(authorized.idempotencyKey) } shouldHaveSize 2
        }

        test("CHECK 위반(amount = 0)은 Conflict 가 아니라 예외다") {
            val zero =
                PaymentFixtures.entry(
                    PaymentLedgerEntryType.AUTHORIZED,
                    idempotencyKey = newKey(),
                    txnId = TxnId("pg_zero"),
                    money = Money.krw(0),
                )

            val failure = shouldThrow<Exception> { append(zero) }

            ConstraintViolations.nameOf(failure) shouldBe "chk_payment_ledger_amount_positive"
        }
    })

private fun newKey(): UUID = UUID.randomUUID()
