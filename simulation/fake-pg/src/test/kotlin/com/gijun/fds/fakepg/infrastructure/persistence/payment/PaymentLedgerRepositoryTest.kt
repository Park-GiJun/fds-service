package com.gijun.fds.fakepg.infrastructure.persistence.payment

import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.IDEMPOTENCY_KEY
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.authorized
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.declined
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.published
import com.gijun.fds.fakepg.infrastructure.persistence.FakePgDatabase
import com.gijun.fds.fakepg.support.FakePgTestDatabase
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.shouldBe
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope

// 원장 Repository 가 기록을 순서대로 읽고, 동시 요청이 겹친 추가를 DuplicateLedgerEntryException 으로 알리는지 진짜 PostgreSQL 로 확인한다 (SIM001 §6.1).
class PaymentLedgerRepositoryTest :
    FunSpec({
        val repository = PaymentLedgerRepository()
        lateinit var db: FakePgDatabase

        beforeEach { db = FakePgTestDatabase.connect() }
        afterEach { db.close() }

        test("처음 온 키면 빈 목록을 돌려준다") {
            db.read { repository.findEntries(IDEMPOTENCY_KEY) }.shouldBeEmpty()
        }

        test("키의 기록을 추가한 순서대로 돌려준다") {
            db.write { repository.append(authorized) }
            db.write { repository.append(published) }

            db.read { repository.findEntries(IDEMPOTENCY_KEY) } shouldBe listOf(authorized, published)
        }

        test("다른 키의 기록은 섞이지 않는다") {
            val otherKey = UUID.fromString("7c9e6679-7425-40de-944b-e07fc1f90ae7")
            db.write { repository.append(authorized) }
            db.write { repository.append(authorized.copy(idempotencyKey = otherKey, txnId = TxnId("pg_other"))) }

            db.read { repository.findEntries(IDEMPOTENCY_KEY) } shouldBe listOf(authorized)
        }

        test("같은 키에 같은 기록을 다시 추가하면 uq_payment_ledger_key_entry 로 알린다") {
            db.write { repository.append(published) }

            val failure = shouldThrow<DuplicateLedgerEntryException> { db.write { repository.append(published) } }

            failure.constraintName shouldBe PaymentLedgerTable.UQ_KEY_ENTRY
        }

        test("판정이 이미 있는 키에 다른 판정을 추가하면 uq_payment_ledger_key_decision 으로 알린다") {
            db.write { repository.append(authorized) }

            val failure = shouldThrow<DuplicateLedgerEntryException> { db.write { repository.append(declined) } }

            failure.constraintName shouldBe PaymentLedgerTable.UQ_KEY_DECISION
        }

        test("다른 키에 같은 txnId 의 기록을 추가하면 uq_payment_ledger_txn_entry 로 알린다") {
            db.write { repository.append(authorized) }

            val failure =
                shouldThrow<DuplicateLedgerEntryException> {
                    db.write { repository.append(authorized.copy(idempotencyKey = UUID.randomUUID())) }
                }

            failure.constraintName shouldBe PaymentLedgerTable.UQ_TXN_ENTRY
        }

        test("중복으로 실패한 트랜잭션은 앞서 추가한 기록까지 롤백되고, 새 트랜잭션에서 다시 읽을 수 있다") {
            db.write { repository.append(authorized) }

            shouldThrow<DuplicateLedgerEntryException> {
                db.write {
                    repository.append(published)
                    repository.append(authorized)
                }
            }

            db.read { repository.findEntries(IDEMPOTENCY_KEY) } shouldBe listOf(authorized)
        }

        test("같은 키의 판정을 동시에 추가하면 하나만 남고 나머지는 DuplicateLedgerEntryException 이다") {
            val attempts = 8
            val results =
                coroutineScope {
                    (1..attempts)
                        .map { n ->
                            async { runCatching { db.write { repository.append(authorized.copy(txnId = TxnId("pg_$n"))) } } }
                        }.awaitAll()
                }

            results.count { it.isSuccess } shouldBe 1
            results.mapNotNull { it.exceptionOrNull() }.all { it is DuplicateLedgerEntryException } shouldBe true
            db.read { repository.findEntries(IDEMPOTENCY_KEY) }.size shouldBe 1
        }
    })
