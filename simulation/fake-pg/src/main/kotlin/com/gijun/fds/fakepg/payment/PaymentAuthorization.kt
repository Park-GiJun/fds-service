package com.gijun.fds.fakepg.payment

import com.gijun.fds.contracts.message.TransactionAuthorizedV1
import com.gijun.fds.fakepg.EventPublishFailedException
import com.gijun.fds.fakepg.InvalidPaymentRequestException
import com.gijun.fds.fakepg.id.TxnIdGenerator
import com.gijun.fds.fakepg.kafka.AuthorizedEventPublisher
import com.gijun.fds.fakepg.persistence.PaymentStore
import java.time.Clock
import kotlinx.coroutines.CancellationException

/**
 * 결제 승인 흐름 (SIM001 §6.1). **이벤트 발행 ack 를 받은 뒤에만 승인 응답을 돌려준다.**
 * 그래서 "이벤트가 나갔다 ⇔ 승인 응답을 받았다 ⇔ 봇이 정답을 발행했다"가 성립한다.
 *
 * 1. Idempotency-Key 로 조회. PUBLISHED 면 저장된 txnId 로 끝 (재발행 없음)
 * 2. 없으면 새 txnId 로 PENDING 저장. 이미 PENDING 이면 그 txnId 를 재사용 (이전 시도가 발행 중 실패)
 * 3. 발행하고 ack 대기. 실패하면 503 — 행은 PENDING 으로 남아 재시도 때 같은 txnId 로 다시 발행한다
 * 4. PUBLISHED 로 갱신
 */
class PaymentAuthorization(
    private val store: PaymentStore,
    private val publisher: AuthorizedEventPublisher,
    private val txnIds: TxnIdGenerator,
    private val clock: Clock,
) {
    suspend fun authorize(request: PaymentRequest): PaymentRecord {
        val now = clock.instant()
        request.simulatedApprovedAt?.let {
            if (it.isAfter(now)) throw InvalidPaymentRequestException("simulatedApprovedAt 이 미래다: $it (SIM001 §2.4)")
        }

        val record =
            store.database.transaction {
                val existing = store.findByIdempotencyKey(request.idempotencyKey)
                if (existing != null) {
                    existing
                } else {
                    store.insertIfAbsent(request.toPendingRecord(txnIds.next(), approvedAt = request.simulatedApprovedAt ?: now), now)
                    // 동시 요청이 먼저 넣었으면 그 행을 쓴다.
                    checkNotNull(store.findByIdempotencyKey(request.idempotencyKey)) { "방금 넣은 payment 행이 없다" }
                }
            }

        when (record.status) {
            PaymentStatus.PUBLISHED -> return record
            PaymentStatus.DECLINED -> throw InvalidPaymentRequestException("거절된 결제다 txnId=${record.txnId}")
            PaymentStatus.PENDING -> Unit
        }

        try {
            publisher.publish(request.toEvent(record))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw EventPublishFailedException(e)
        }

        store.database.transaction { store.updateStatus(request.idempotencyKey, PaymentStatus.PUBLISHED, clock.instant()) }
        return record.copy(status = PaymentStatus.PUBLISHED)
    }

    // 재시도 요청의 본문이 처음과 다르더라도 txnId · userId · 금액 · approvedAt 은 저장된 값을 쓴다.
    private fun PaymentRequest.toEvent(record: PaymentRecord): TransactionAuthorizedV1 =
        TransactionAuthorizedV1(
            txnId = record.txnId,
            userId = record.userId,
            cardMasked = cardMasked,
            merchantId = merchantId,
            mcc = mcc,
            amount = record.money.amount,
            currency = record.money.currency,
            channel = channel,
            country = country,
            approvedAt = checkNotNull(record.approvedAt) { "승인된 결제에 approvedAt 이 없다 txnId=${record.txnId}" },
        )
}
