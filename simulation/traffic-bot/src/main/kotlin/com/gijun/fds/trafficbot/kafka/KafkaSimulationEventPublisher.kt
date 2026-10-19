package com.gijun.fds.trafficbot.kafka

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.contracts.EventEnvelope
import com.gijun.fds.contracts.FdsTopics
import com.gijun.fds.contracts.message.GroundTruthRecordedV1
import com.gijun.fds.contracts.message.RunStartedV1
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.trafficbot.id.EventIdGenerator
import java.time.Clock
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.apache.kafka.clients.producer.Producer
import org.apache.kafka.clients.producer.ProducerRecord

/**
 * 순수 kafka-clients 로 발행한다 (ADR-0002). 직렬화는 [ContractJson] (ADR-0007).
 *
 * - 레코드 timestamp 를 지정하지 않는다. 발행 시각(CreateTime)이어야 보존 7일이 과거 거래 정답에 걸리지 않는다 (SIM001 §2.5)
 * - envelope `occurredAt`은 기록한 시각(벽시계)이다. 거래 시각은 정답이 아니라 FDS 이벤트(`approvedAt`)에 있다
 */
class KafkaSimulationEventPublisher(
    private val producer: Producer<String, String>,
    private val eventIds: EventIdGenerator,
    private val clock: Clock,
) : SimulationEventPublisher {
    override suspend fun publishRunStarted(event: RunStartedV1) {
        send(FdsTopics.RUN_STARTED_V1, event.runId, event)
    }

    override suspend fun publishGroundTruthRecorded(
        userId: UserId,
        event: GroundTruthRecordedV1,
    ) {
        send(FdsTopics.GROUND_TRUTH_RECORDED_V1, userId.value, event)
    }

    private suspend fun <T> send(
        topic: String,
        key: String,
        payload: T,
    ) {
        val envelope =
            EventEnvelope.forTopic(
                topic = topic,
                eventId = eventIds.next(),
                occurredAt = clock.instant(),
                producer = PRODUCER,
                payload = payload,
            )
        val record = ProducerRecord(topic, key, ContractJson.write(envelope))
        // send() 는 메타데이터를 기다리며 max.block.ms 까지 막힐 수 있어 IO 디스패처에서 부른다.
        withContext(Dispatchers.IO) {
            suspendCancellableCoroutine { continuation ->
                producer.send(record) { _, exception ->
                    if (exception == null) continuation.resume(Unit) else continuation.resumeWithException(exception)
                }
            }
        }
    }

    private companion object {
        const val PRODUCER = "traffic-bot"
    }
}
