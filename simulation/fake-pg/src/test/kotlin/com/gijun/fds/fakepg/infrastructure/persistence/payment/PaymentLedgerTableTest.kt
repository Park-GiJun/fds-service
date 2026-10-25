package com.gijun.fds.fakepg.infrastructure.persistence.payment

import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModel
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.IDEMPOTENCY_KEY
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.authorized
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.declined
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.published
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryType
import com.gijun.fds.fakepg.infrastructure.persistence.ConstraintViolations
import com.gijun.fds.fakepg.infrastructure.persistence.FakePgDatabase
import com.gijun.fds.fakepg.support.FakePgTestDatabase
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.nulls.shouldNotBeNull
import io.kotest.matchers.shouldBe
import java.util.UUID
import kotlinx.coroutines.flow.toList
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.insert
import org.jetbrains.exposed.v1.r2dbc.selectAll

// 표 정의가 V1__payment_ledger.sql 과 맞는지, 동시 요청을 막는 제약이 실제로 걸리는지 진짜 PostgreSQL 로 확인한다 (SIM001 §6.1).
class PaymentLedgerTableTest :
    FunSpec({
        lateinit var db: FakePgDatabase

        beforeEach { db = FakePgTestDatabase.connect() }
        afterEach { db.close() }

        suspend fun append(entry: PaymentLedgerEntryModel) = db.write { PaymentLedgerTable.insert { PaymentLedgerTable.assign(it, entry) } }

        suspend fun entriesOf(key: UUID): List<PaymentLedgerEntryModel> =
            db.read {
                PaymentLedgerTable
                    .selectAll()
                    .where { PaymentLedgerTable.idempotencyKey eq key }
                    .toList()
                    .map(PaymentLedgerTable::toModel)
            }

        test("AUTHORIZED 와 PUBLISHED 를 같은 키로 쌓으면 assign 한 그대로 toModel 로 돌아온다") {
            append(authorized)
            append(published)

            entriesOf(IDEMPOTENCY_KEY) shouldContainExactlyInAnyOrder listOf(authorized, published)
        }

        test("DECLINED 는 txnId 와 approvedAt 을 NULL 로 왕복한다") {
            append(declined)

            entriesOf(IDEMPOTENCY_KEY) shouldBe listOf(declined)
        }

        test("approvedAt 은 마이크로초까지 UTC Instant 로 왕복하고 createdAt 과 id 는 DB 가 채운다") {
            append(authorized)

            val row = db.read { PaymentLedgerTable.selectAll().toList().single() }

            row[PaymentLedgerTable.approvedAt] shouldBe authorized.approvedAt
            row[PaymentLedgerTable.createdAt].shouldNotBeNull()
            row[PaymentLedgerTable.id] shouldBe 1L
        }

        test("같은 키에 같은 기록을 두 번 추가하면 uq_payment_ledger_key_entry 가 막는다") {
            append(published)

            val failure = shouldThrow<Exception> { append(published.copy(txnId = TxnId("pg_other"))) }

            ConstraintViolations.nameOf(failure) shouldBe PaymentLedgerTable.UQ_KEY_ENTRY
        }

        test("같은 키에 AUTHORIZED 와 DECLINED 를 함께 두면 uq_payment_ledger_key_decision 이 막는다") {
            append(authorized)

            val failure = shouldThrow<Exception> { append(declined) }

            ConstraintViolations.nameOf(failure) shouldBe PaymentLedgerTable.UQ_KEY_DECISION
        }

        test("DECLINED 뒤에 AUTHORIZED 를 추가해도 uq_payment_ledger_key_decision 이 막는다") {
            append(declined)

            val failure = shouldThrow<Exception> { append(authorized) }

            ConstraintViolations.nameOf(failure) shouldBe PaymentLedgerTable.UQ_KEY_DECISION
        }

        test("다른 키라도 같은 txnId 에 같은 기록을 두 번 추가하면 uq_payment_ledger_txn_entry 가 막는다") {
            append(authorized)

            val failure = shouldThrow<Exception> { append(authorized.copy(idempotencyKey = UUID.randomUUID())) }

            ConstraintViolations.nameOf(failure) shouldBe PaymentLedgerTable.UQ_TXN_ENTRY
        }

        // 아래 두 CHECK 는 모델 불변식이 먼저 막으므로 모델을 거치지 않고 직접 넣어 DB 쪽 방어선을 확인한다.

        test("금액이 0 이면 chk_payment_ledger_amount_positive 가 막는다") {
            val failure =
                shouldThrow<Exception> {
                    db.write {
                        PaymentLedgerTable.insert {
                            PaymentLedgerTable.assign(it, authorized)
                            it[amount] = 0L
                        }
                    }
                }

            ConstraintViolations.nameOf(failure) shouldBe "chk_payment_ledger_amount_positive"
        }

        test("AUTHORIZED 에 txnId 가 없으면 chk_payment_ledger_txn_id 가 막는다") {
            val failure =
                shouldThrow<Exception> {
                    db.write {
                        PaymentLedgerTable.insert {
                            PaymentLedgerTable.assign(it, authorized)
                            it[txnId] = null
                        }
                    }
                }

            ConstraintViolations.nameOf(failure) shouldBe "chk_payment_ledger_txn_id"
        }

        test("제약 위반이 난 트랜잭션은 앞서 넣은 기록까지 함께 롤백된다") {
            append(authorized)

            shouldThrow<Exception> {
                db.write {
                    PaymentLedgerTable.insert { PaymentLedgerTable.assign(it, published) }
                    PaymentLedgerTable.insert { PaymentLedgerTable.assign(it, authorized) }
                }
            }

            entriesOf(IDEMPOTENCY_KEY).map { it.entryType } shouldBe listOf(PaymentLedgerEntryType.AUTHORIZED)
        }
    })
