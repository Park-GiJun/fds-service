package com.gijun.fds.fakepg.payment

import com.gijun.fds.contracts.message.TransactionAuthorizedV1
import com.gijun.fds.fakepg.EventPublishFailedException
import com.gijun.fds.fakepg.InvalidPaymentRequestException
import com.gijun.fds.fakepg.PaymentDeclinedException
import com.gijun.fds.fakepg.fault.FaultInjector
import com.gijun.fds.fakepg.id.TxnIdGenerator
import com.gijun.fds.fakepg.kafka.AuthorizedEventPublisher
import com.gijun.fds.fakepg.ledger.PaymentLedger
import com.gijun.fds.fakepg.ledger.PaymentLedgerConflictException
import com.gijun.fds.fakepg.ledger.PaymentLedgerEntry
import com.gijun.fds.fakepg.ledger.PaymentLedgerEntryType
import io.github.oshai.kotlinlogging.KotlinLogging
import java.time.Clock
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val log = KotlinLogging.logger {}

/**
 * 결제 승인 흐름 (SIM001 §6.1). 결제 기록은 **원장(append-only)** 이고, **발행 ack 를 받은 뒤에만 200 을 돌려준다.**
 * 그래서 "이벤트가 나갔다 ⇔ 승인 응답을 받았다 ⇔ 봇이 정답을 발행했다"가 성립한다.
 *
 * 1. 원장 조회. `PUBLISHED`가 있으면 그 txnId 로 끝 (재발행 없음). `DECLINED`가 있으면 402
 * 2. 판정 기록이 없으면 승인/거절 판정. 거절이면 `DECLINED` 추가 후 402
 * 3. 승인이면 새 txnId 로 `AUTHORIZED` 추가. 이미 `AUTHORIZED`만 있으면 그 txnId 를 재사용
 * 4. 발행하고 ack 대기. 실패하면 503 — `AUTHORIZED`만 남아 재시도 때 3에서 재사용한다
 * 5. `PUBLISHED` 추가
 *
 * 같은 키의 동시 요청이 2·3·5 추가에서 겹치면 UNIQUE 위반이 나고, 진 쪽은 1부터 다시 읽는다.
 *
 * @param backgroundScope 순서 뒤바뀜 장애에서 늦게 발행할 작업을 띄우는 곳. 애플리케이션이 소유하고 종료할 때 취소한다
 */
class PaymentAuthorization(
    private val ledger: PaymentLedger,
    private val publisher: AuthorizedEventPublisher,
    private val txnIds: TxnIdGenerator,
    private val faults: FaultInjector,
    private val clock: Clock,
    private val backgroundScope: CoroutineScope,
) {
    suspend fun authorize(request: PaymentRequest): ApprovedPayment {
        request.simulatedApprovedAt?.let {
            // 가상 시계는 벽시계를 앞지르지 않는다 (SIM001 §2.4).
            if (it.isAfter(clock.instant())) throw InvalidPaymentRequestException("simulatedApprovedAt 이 미래다: $it (SIM001 §2.4)")
        }
        repeat(MAX_ATTEMPTS) { attempt ->
            try {
                return authorizeOnce(request)
            } catch (e: PaymentLedgerConflictException) {
                log.debug { "원장 기록 경합, 다시 읽는다 idempotencyKey=${request.idempotencyKey} attempt=$attempt constraint=${e.constraintName}" }
            }
        }
        // 판정 하나 · PUBLISHED 하나뿐이라 정상이면 두 번 안에 끝난다. 여기 오면 원장이 이상하다.
        error("원장 기록 경합이 ${MAX_ATTEMPTS}번 이어졌다 idempotencyKey=${request.idempotencyKey}")
    }

    private suspend fun authorizeOnce(request: PaymentRequest): ApprovedPayment {
        val history = ledger.findHistory(request.idempotencyKey)
        history.published?.let { return it.toApproved() }
        if (history.declined != null) throw PaymentDeclinedException(request.idempotencyKey.toString())

        val authorized = history.authorized ?: decide(request)
        val event = request.toEvent(authorized)
        val copies = if (faults.shouldDuplicate()) DUPLICATED_COPIES else 1

        val reorderDelayMs = faults.reorderDelayMs()
        if (reorderDelayMs != null) {
            // SIM001 §6.2 순서 뒤바뀜: "ack 후 200"을 일부러 깬다. 발행 전에 죽으면 AUTHORIZED 만 남는다 (장애 실험 전용).
            backgroundScope.launch { publishLater(authorized, event, copies, reorderDelayMs) }
            return authorized.toApproved()
        }

        try {
            publisher.publishTransactionAuthorized(event, copies)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw EventPublishFailedException(e)
        }
        ledger.appendEntry(authorized.copy(entryType = PaymentLedgerEntryType.PUBLISHED))
        return authorized.toApproved()
    }

    /** 2 · 3단계. 거절이면 `DECLINED`를 남기고 402, 승인이면 `AUTHORIZED`를 남긴다. */
    private suspend fun decide(request: PaymentRequest): PaymentLedgerEntry {
        if (faults.shouldDecline()) {
            ledger.appendEntry(request.toEntry(PaymentLedgerEntryType.DECLINED))
            throw PaymentDeclinedException(request.idempotencyKey.toString())
        }
        val authorized = request.toEntry(PaymentLedgerEntryType.AUTHORIZED)
        ledger.appendEntry(authorized)
        return authorized
    }

    private suspend fun publishLater(
        authorized: PaymentLedgerEntry,
        event: TransactionAuthorizedV1,
        copies: Int,
        delayMs: Long,
    ) {
        delay(delayMs)
        try {
            publisher.publishTransactionAuthorized(event, copies)
            ledger.appendEntry(authorized.copy(entryType = PaymentLedgerEntryType.PUBLISHED))
        } catch (e: CancellationException) {
            throw e
        } catch (e: PaymentLedgerConflictException) {
            // 그사이 같은 키의 재시도가 먼저 발행하고 PUBLISHED 를 남겼다. 이벤트는 두 번 나갔고 FDS 는 멱등이다.
            log.debug { "늦은 발행 전에 PUBLISHED 가 이미 있다 txnId=${event.txnId.value} constraint=${e.constraintName}" }
        } catch (e: Exception) {
            log.warn(e) { "늦은 발행 실패. AUTHORIZED 만 남는다 txnId=${event.txnId.value} userId=${event.userId.value}" }
        }
    }

    private fun PaymentRequest.toEntry(type: PaymentLedgerEntryType): PaymentLedgerEntry {
        val isDeclined = type == PaymentLedgerEntryType.DECLINED
        return PaymentLedgerEntry(
            idempotencyKey = idempotencyKey,
            entryType = type,
            txnId = if (isDeclined) null else txnIds.next(),
            userId = userId,
            money = money,
            approvedAt = if (isDeclined) null else simulatedApprovedAt ?: clock.instant(),
        )
    }

    // 재시도 요청의 본문이 처음과 다르더라도 txnId · userId · 금액 · approvedAt 은 원장 값을 쓴다.
    private fun PaymentRequest.toEvent(authorized: PaymentLedgerEntry): TransactionAuthorizedV1 =
        TransactionAuthorizedV1(
            txnId = authorized.requireTxnId(),
            userId = authorized.userId,
            cardMasked = cardMasked,
            merchantId = merchantId,
            mcc = mcc,
            amount = authorized.money.amount,
            currency = authorized.money.currency,
            channel = channel,
            country = country,
            approvedAt = authorized.requireApprovedAt(),
        )

    private fun PaymentLedgerEntry.toApproved(): ApprovedPayment = ApprovedPayment(requireTxnId(), requireApprovedAt())

    private fun PaymentLedgerEntry.requireTxnId() = checkNotNull(txnId) { "$entryType 기록에 txnId 가 없다 (chk_payment_ledger_txn_id)" }

    private fun PaymentLedgerEntry.requireApprovedAt() = checkNotNull(approvedAt) { "$entryType 기록에 approvedAt 이 없다 txnId=${txnId?.value}" }

    private companion object {
        const val MAX_ATTEMPTS = 3
        const val DUPLICATED_COPIES = 2
    }
}
