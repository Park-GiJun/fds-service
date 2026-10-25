package com.gijun.fds.fakepg.infrastructure.kafka

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.contracts.EventEnvelope
import com.gijun.fds.contracts.message.TransactionAuthorizedV1
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.uuid.ExperimentalUuidApi
import kotlin.uuid.Uuid
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.apache.kafka.clients.producer.Producer
import org.apache.kafka.clients.producer.ProducerRecord

/**
 * `payment.transaction.authorized.v1` 발행. service 테스트가 발행 실패를 흉내 내야 해서 인터페이스로 뺐다 (SIM001 §8.2).
 * 시그니처에는 contracts 타입만 쓴다. kafka-clients 타입은 구현 밖으로 나가지 않는다.
 */
interface PaymentEventPublisher {
    /** 발행 ack 를 받을 때까지 suspend 한다. ack 를 받지 못하면 예외를 던진다. */
    suspend fun publishTransactionAuthorized(payload: TransactionAuthorizedV1)
}

/**
 * kafka-clients 로 발행한다. key = `userId`, value = [ContractJson]으로 직렬화한 envelope.
 * 레코드 timestamp 는 지정하지 않는다 (발행 시각). `approvedAt`을 넣으면 보존 기간 때문에 과거 거래가 바로 삭제 대상이 된다 (SIM001 §2.5).
 */
class KafkaPaymentEventPublisher(
    private val producer: Producer<String, String>,
) : PaymentEventPublisher {
    @OptIn(ExperimentalUuidApi::class)
    override suspend fun publishTransactionAuthorized(payload: TransactionAuthorizedV1) {
        // 재시도마다 eventId 는 새로 만든다. FDS 는 txnId 로 멱등 처리한다.
        val envelope =
            EventEnvelope.forTopic(
                topic = FakePgKafka.TOPIC,
                eventId = Uuid.generateV7().toString(),
                occurredAt = payload.approvedAt,
                producer = FakePgKafka.PRODUCER_NAME,
                payload = payload,
            )
        val record = ProducerRecord(FakePgKafka.TOPIC, payload.userId.value, ContractJson.write(envelope))
        // send() 는 버퍼가 차면 max.block.ms 동안 호출 스레드를 막을 수 있어 IO 디스패처에서 부른다.
        withContext(Dispatchers.IO) { producer.sendAndAwait(record) }
    }
}

// Future.get() 으로 기다리면 ack 가 올 때까지 스레드가 막힌다. 콜백을 코루틴 재개로 바꾼다.
private suspend fun <K, V> Producer<K, V>.sendAndAwait(record: ProducerRecord<K, V>) {
    suspendCancellableCoroutine { continuation ->
        send(record) { _, exception ->
            if (exception == null) continuation.resume(Unit) else continuation.resumeWithException(exception)
        }
    }
}
