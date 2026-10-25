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

interface PaymentEventPublisher {
    suspend fun publishTransactionAuthorized(payload: TransactionAuthorizedV1)
}

class KafkaPaymentEventPublisher(
    private val producer: Producer<String, String>,
) : PaymentEventPublisher {
    @OptIn(ExperimentalUuidApi::class)
    override suspend fun publishTransactionAuthorized(payload: TransactionAuthorizedV1) {
        val envelope =
            EventEnvelope.forTopic(
                topic = FakePgKafka.TOPIC,
                eventId = Uuid.generateV7().toString(),
                occurredAt = payload.approvedAt,
                producer = FakePgKafka.PRODUCER_NAME,
                payload = payload,
            )
        val record = ProducerRecord(FakePgKafka.TOPIC, payload.userId.value, ContractJson.write(envelope))
        withContext(Dispatchers.IO) { producer.sendAndAwait(record) }
    }
}

private suspend fun <K, V> Producer<K, V>.sendAndAwait(record: ProducerRecord<K, V>) {
    suspendCancellableCoroutine { continuation ->
        send(record) { _, exception ->
            if (exception == null) continuation.resume(Unit) else continuation.resumeWithException(exception)
        }
    }
}
