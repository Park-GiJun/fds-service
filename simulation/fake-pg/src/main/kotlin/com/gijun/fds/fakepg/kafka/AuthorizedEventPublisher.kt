package com.gijun.fds.fakepg.kafka

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.contracts.EventEnvelope
import com.gijun.fds.contracts.FdsTopics
import com.gijun.fds.contracts.message.TransactionAuthorizedV1
import com.gijun.fds.fakepg.id.EventIdGenerator
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.apache.kafka.clients.producer.Producer
import org.apache.kafka.clients.producer.ProducerRecord

/**
 * `payment.transaction.authorized.v1` 발행. **브로커 ack 를 받을 때까지 기다린다** (SIM001 §6.1).
 *
 * - key = `userId` (사용자 단위 순서, ADR-0005)
 * - 레코드 timestamp 를 지정하지 않는다. 발행 시각(CreateTime)이어야 보존 7일이 과거 approvedAt 에 걸리지 않는다 (SIM001 §2.5)
 */
class AuthorizedEventPublisher(
    private val producer: Producer<String, String>,
    private val eventIds: EventIdGenerator,
) {
    /**
     * 봉투 하나를 만들어 [copies]번 보낸다. 2 이상은 중복 발행 장애 주입이다 — 같은 `eventId`가 그대로 다시 나간다 (SIM001 §6.2).
     * 앞 레코드의 ack 를 받은 뒤 다음을 보낸다.
     */
    suspend fun publishTransactionAuthorized(
        event: TransactionAuthorizedV1,
        copies: Int = 1,
    ) {
        require(copies >= 1) { "발행 횟수는 1 이상이어야 한다: $copies" }
        val envelope =
            EventEnvelope.forTopic(
                topic = FdsTopics.TRANSACTION_AUTHORIZED_V1,
                eventId = eventIds.next(),
                occurredAt = event.approvedAt,
                producer = PRODUCER,
                payload = event,
            )
        val value = ContractJson.write(envelope)
        repeat(copies) {
            send(ProducerRecord(FdsTopics.TRANSACTION_AUTHORIZED_V1, event.userId.value, value))
        }
    }

    // send() 는 메타데이터를 기다리며 max.block.ms 까지 막힐 수 있어 IO 디스패처에서 부른다.
    private suspend fun send(record: ProducerRecord<String, String>) {
        withContext(Dispatchers.IO) {
            suspendCancellableCoroutine { continuation ->
                producer.send(record) { _, exception ->
                    if (exception == null) continuation.resume(Unit) else continuation.resumeWithException(exception)
                }
            }
        }
    }

    private companion object {
        const val PRODUCER = "fake-pg"
    }
}
