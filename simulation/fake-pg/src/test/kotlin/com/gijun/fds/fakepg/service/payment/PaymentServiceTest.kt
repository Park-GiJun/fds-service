package com.gijun.fds.fakepg.service.payment

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.declined
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryType
import com.gijun.fds.fakepg.domain.payment.PaymentModelFixtures.payment
import com.gijun.fds.fakepg.domain.payment.ServerFailurePolicy
import com.gijun.fds.fakepg.domain.payment.TxnIdGenerator
import com.gijun.fds.fakepg.exception.IdempotencyKeyMismatchException
import com.gijun.fds.fakepg.exception.InvalidPaymentRequestException
import com.gijun.fds.fakepg.exception.PaymentDeclinedException
import com.gijun.fds.fakepg.exception.PgUnavailableException
import com.gijun.fds.fakepg.infrastructure.persistence.FakePgDatabase
import com.gijun.fds.fakepg.infrastructure.persistence.payment.PaymentLedgerRepository
import com.gijun.fds.fakepg.infrastructure.persistence.payment.PaymentLedgerTable
import com.gijun.fds.fakepg.support.FakePgTestDatabase
import com.gijun.fds.fakepg.support.RecordingPaymentEventPublisher
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import java.time.Clock
import java.time.Duration
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import org.jetbrains.exposed.v1.r2dbc.selectAll

class PaymentServiceTest :
    FunSpec({
        val now = Instant.parse("2026-10-25T03:15:30.123456789Z")
        val clock = Clock.fixed(now, ZoneOffset.UTC)
        val key = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e")
        val ledger = PaymentLedgerRepository()
        val noFailure = ServerFailurePolicy(0.0, Random(1))
        val alwaysFailing = ServerFailurePolicy(1.0, Random(1))

        lateinit var db: FakePgDatabase
        lateinit var publisher: RecordingPaymentEventPublisher
        lateinit var service: PaymentService

        fun serviceWith(
            serverFailure: ServerFailurePolicy = noFailure,
            at: Clock = clock,
        ) = PaymentService(db, ledger, publisher, TxnIdGenerator(at, Random(1)), at, serverFailure)

        beforeEach {
            db = FakePgTestDatabase.connect()
            publisher = RecordingPaymentEventPublisher()
            service = serviceWith()
        }
        afterEach { db.close() }

        suspend fun entryTypes() = db.read { ledger.findEntries(key) }.map { it.entryType }

        test("서버 장애에 걸리면 503 이고 원장도 발행도 건드리지 않는다") {
            shouldThrow<PgUnavailableException> { serviceWith(serverFailure = alwaysFailing).authorize(key, payment) }

            db.read { PaymentLedgerTable.selectAll().count() } shouldBe 0L
            publisher.published.shouldBeEmpty()
        }

        test("서버 장애 뒤 같은 키로 재시도하면 처음 온 요청처럼 승인한다") {
            shouldThrow<PgUnavailableException> { serviceWith(serverFailure = alwaysFailing).authorize(key, payment) }

            val result = service.authorize(key, payment)

            result.entryType shouldBe PaymentLedgerEntryType.PUBLISHED
            entryTypes() shouldBe listOf(PaymentLedgerEntryType.AUTHORIZED, PaymentLedgerEntryType.PUBLISHED)
            publisher.published shouldHaveSize 1
        }

        test("서버 장애 판정은 원장 조회와 승인 시각 검사보다 먼저다: 미래 simulatedApprovedAt 이라도 장애면 503") {
            shouldThrow<PgUnavailableException> {
                serviceWith(serverFailure = alwaysFailing).authorize(key, payment.copy(simulatedApprovedAt = now.plusSeconds(1)))
            }
        }

        test("처음 온 요청은 AUTHORIZED → 발행 → PUBLISHED 를 남기고 PUBLISHED 기록을 돌려준다") {
            val result = service.authorize(key, payment)

            result.entryType shouldBe PaymentLedgerEntryType.PUBLISHED
            entryTypes() shouldBe listOf(PaymentLedgerEntryType.AUTHORIZED, PaymentLedgerEntryType.PUBLISHED)
            publisher.published.single().txnId shouldBe result.txnId
        }

        test("approvedAt 은 시계 값을 마이크로초로 자른 것이다") {
            val result = service.authorize(key, payment)

            result.approvedAt shouldBe Instant.parse("2026-10-25T03:15:30.123456Z")
            publisher.published.single().approvedAt shouldBe result.approvedAt
        }

        test("같은 키로 다시 오면 같은 txnId · approvedAt 을 돌려주고 다시 발행하지 않는다") {
            val first = service.authorize(key, payment)
            val second = service.authorize(key, payment)

            second shouldBe first
            publisher.published shouldHaveSize 1
        }

        test("발행이 실패하면 503 이고 AUTHORIZED 만 남는다") {
            publisher.failNext()

            shouldThrow<PgUnavailableException> { service.authorize(key, payment) }

            entryTypes() shouldBe listOf(PaymentLedgerEntryType.AUTHORIZED)
            publisher.published.shouldBeEmpty()
        }

        test("발행 실패 뒤 같은 키로 재시도하면 같은 txnId · approvedAt 으로 다시 발행한다") {
            publisher.failNext()
            shouldThrow<PgUnavailableException> { service.authorize(key, payment) }
            val authorized = db.read { ledger.findEntries(key) }.single()

            val later = Clock.offset(clock, Duration.ofMinutes(5))
            val retried = serviceWith(at = later).authorize(key, payment)

            retried.txnId shouldBe authorized.txnId
            retried.approvedAt shouldBe authorized.approvedAt
            publisher.published.single().approvedAt shouldBe authorized.approvedAt
            entryTypes() shouldBe listOf(PaymentLedgerEntryType.AUTHORIZED, PaymentLedgerEntryType.PUBLISHED)
        }

        test("원장은 UPDATE 없이 기록만 쌓인다 (실패 · 재시도 · 재요청 뒤에도 행 2개)") {
            publisher.failNext()
            shouldThrow<PgUnavailableException> { service.authorize(key, payment) }
            service.authorize(key, payment)
            service.authorize(key, payment)

            db.read { PaymentLedgerTable.selectAll().count() } shouldBe 2L
        }

        test("같은 키로 동시에 와도 판정 기록은 하나이고 모든 응답의 txnId 가 같다") {
            val results =
                coroutineScope {
                    List(8) { async { service.authorize(key, payment) } }.awaitAll()
                }

            results.map { it.txnId }.toSet() shouldHaveSize 1
            entryTypes() shouldBe listOf(PaymentLedgerEntryType.AUTHORIZED, PaymentLedgerEntryType.PUBLISHED)
            publisher.published.map { it.txnId }.toSet() shouldBe setOf(results.first().txnId)
        }

        test("같은 키에 userId · 금액 · 통화가 다른 결제가 오면 422 이고 기록은 그대로다") {
            service.authorize(key, payment)

            shouldThrow<IdempotencyKeyMismatchException> { service.authorize(key, payment.copy(money = Money.krw(99_000))) }
            shouldThrow<IdempotencyKeyMismatchException> { service.authorize(key, payment.copy(userId = UserId("u_other"))) }

            entryTypes() shouldBe listOf(PaymentLedgerEntryType.AUTHORIZED, PaymentLedgerEntryType.PUBLISHED)
            publisher.published shouldHaveSize 1
        }

        test("발행이 실패한 키에 다른 결제가 오면 재발행하지 않고 422") {
            publisher.failNext()
            shouldThrow<PgUnavailableException> { service.authorize(key, payment) }

            shouldThrow<IdempotencyKeyMismatchException> { service.authorize(key, payment.copy(money = Money.krw(99_000))) }

            publisher.published.shouldBeEmpty()
        }

        test("simulatedApprovedAt 이 있으면 그 값을 마이크로초로 잘라 approvedAt 으로 쓴다") {
            val simulated = Instant.parse("2026-07-27T09:00:00.987654321Z")

            val result = service.authorize(key, payment.copy(simulatedApprovedAt = simulated))

            result.approvedAt shouldBe Instant.parse("2026-07-27T09:00:00.987654Z")
        }

        test("simulatedApprovedAt 이 현재보다 미래면 400 이고 아무것도 기록하지 않는다") {
            shouldThrow<InvalidPaymentRequestException> {
                service.authorize(key, payment.copy(simulatedApprovedAt = now.plusSeconds(1)))
            }

            entryTypes().shouldBeEmpty()
        }

        test("DECLINED 가 있는 키면 402") {
            db.write { ledger.append(declined.copy(idempotencyKey = key)) }

            shouldThrow<PaymentDeclinedException> { service.authorize(key, payment) }
        }
    })
