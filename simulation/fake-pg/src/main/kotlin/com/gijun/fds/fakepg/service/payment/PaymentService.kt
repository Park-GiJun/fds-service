package com.gijun.fds.fakepg.service.payment

import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModel
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryType
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerState
import com.gijun.fds.fakepg.domain.payment.PaymentModel
import com.gijun.fds.fakepg.domain.payment.TxnIdGenerator
import com.gijun.fds.fakepg.exception.IdempotencyKeyMismatchException
import com.gijun.fds.fakepg.exception.InvalidPaymentRequestException
import com.gijun.fds.fakepg.exception.PaymentDeclinedException
import com.gijun.fds.fakepg.exception.PgUnavailableException
import com.gijun.fds.fakepg.infrastructure.kafka.PaymentEventPublisher
import com.gijun.fds.fakepg.infrastructure.persistence.FakePgDatabase
import com.gijun.fds.fakepg.infrastructure.persistence.payment.DuplicateLedgerEntryException
import com.gijun.fds.fakepg.infrastructure.persistence.payment.PaymentLedgerRepository
import io.github.oshai.kotlinlogging.KotlinLogging
import java.time.Clock
import java.time.Instant
import java.time.temporal.ChronoUnit
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

private val log = KotlinLogging.logger {}

/**
 * 결제 승인 흐름 (SIM001 §6.1): 원장 조회 → 판정 → `AUTHORIZED` 기록 → 발행(ack 대기) → `PUBLISHED` 기록.
 *
 * 단계마다 짧은 트랜잭션을 쓰고 **발행은 트랜잭션 밖**에서 한다. ack 대기가 커넥션을 붙잡으면 동시 요청 몇 개로 풀이 바닥난다.
 * 같은 키의 동시 요청과 기록이 겹치면 처음부터 다시 읽는다 (최대 [MAX_ATTEMPTS]회).
 */
class PaymentService(
    private val database: FakePgDatabase,
    private val ledger: PaymentLedgerRepository,
    private val publisher: PaymentEventPublisher,
    private val txnIds: TxnIdGenerator,
    private val clock: Clock,
) {
    /** 승인하고 발행까지 끝낸 `PUBLISHED` 기록을 돌려준다. 같은 키로 다시 오면 같은 기록을 돌려준다. */
    suspend fun authorize(
        idempotencyKey: UUID,
        payment: PaymentModel,
    ): PaymentLedgerEntryModel {
        repeat(MAX_ATTEMPTS) { attempt ->
            try {
                return authorizeOnce(idempotencyKey, payment)
            } catch (e: DuplicateLedgerEntryException) {
                // 동시 요청이 먼저 기록했다. 다시 읽으면 그 기록을 이어받는다.
                log.info { "원장 기록이 겹쳐 다시 읽는다 (${attempt + 1}/$MAX_ATTEMPTS): ${e.constraintName}" }
            }
        }
        throw PgUnavailableException("같은 Idempotency-Key 의 동시 요청과 $MAX_ATTEMPTS 번 겹쳤다")
    }

    private suspend fun authorizeOnce(
        idempotencyKey: UUID,
        payment: PaymentModel,
    ): PaymentLedgerEntryModel {
        val state = PaymentLedgerState.of(database.read { ledger.findEntries(idempotencyKey) })
        if (state is PaymentLedgerState.Recorded && !payment.isSamePaymentAs(state.entry)) {
            throw IdempotencyKeyMismatchException("Idempotency-Key $idempotencyKey 는 다른 결제에 이미 쓰였다")
        }
        val authorized =
            when (state) {
                is PaymentLedgerState.Published -> return state.entry

                is PaymentLedgerState.Declined -> throw PaymentDeclinedException("거절된 결제다: $idempotencyKey")

                // 이전 시도가 발행 중 실패했다. 기록의 txnId · approvedAt 을 그대로 다시 쓴다.
                is PaymentLedgerState.Authorized -> state.entry

                PaymentLedgerState.New -> newAuthorization(idempotencyKey, payment).also { database.write { ledger.append(it) } }
            }

        publish(payment, authorized)

        val published = authorized.copy(entryType = PaymentLedgerEntryType.PUBLISHED)
        database.write { ledger.append(published) }
        log.info { "결제 승인 txnId=${published.txnId}" }
        return published
    }

    private fun newAuthorization(
        idempotencyKey: UUID,
        payment: PaymentModel,
    ): PaymentLedgerEntryModel =
        PaymentLedgerEntryModel(
            idempotencyKey = idempotencyKey,
            entryType = PaymentLedgerEntryType.AUTHORIZED,
            txnId = txnIds.next(),
            userId = payment.userId,
            money = payment.money,
            approvedAt = approvedAtOf(payment),
        )

    // 원장 TIMESTAMPTZ 가 마이크로초까지라 자른다. 자르지 않으면 첫 발행과 재발행의 approvedAt 이 달라진다.
    private fun approvedAtOf(payment: PaymentModel): Instant {
        val now = clock.instant()
        val simulated = payment.simulatedApprovedAt ?: return now.truncatedTo(ChronoUnit.MICROS)
        if (simulated.isAfter(now)) {
            throw InvalidPaymentRequestException("simulatedApprovedAt 이 현재보다 미래다: $simulated")
        }
        return simulated.truncatedTo(ChronoUnit.MICROS)
    }

    private suspend fun publish(
        payment: PaymentModel,
        authorized: PaymentLedgerEntryModel,
    ) {
        val event =
            payment.toAuthorizedEvent(
                txnId = checkNotNull(authorized.txnId) { "AUTHORIZED 기록에 txnId 가 없다" },
                approvedAt = checkNotNull(authorized.approvedAt) { "AUTHORIZED 기록에 approvedAt 이 없다" },
            )
        try {
            publisher.publishTransactionAuthorized(event)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // AUTHORIZED 만 남는다. 같은 키로 재시도하면 같은 txnId 로 다시 발행한다.
            throw PgUnavailableException("발행 ack 를 받지 못했다: txnId=${event.txnId}", e)
        }
    }

    private companion object {
        // 겹칠 수 있는 곳은 AUTHORIZED 추가와 PUBLISHED 추가 두 번뿐이라 3회면 충분하다.
        const val MAX_ATTEMPTS = 3
    }
}
