package com.gijun.fds.contracts

import java.time.Instant

/**
 * 모든 Kafka 메시지 value 의 공통 봉투 (ADR-0007).
 *
 * 호환 규칙: 필드 추가만 허용한다. 삭제나 의미 변경은 `v{N+1}` 토픽으로 한다.
 *
 * @property eventId 발행자가 만든 UUIDv7 문자열. 소비자 멱등 키로 쓸 수 있다
 * @property eventType 토픽 이름에서 `.v<N>`을 뺀 것 ([FdsTopics.eventTypeOf])
 * @property schemaVersion 토픽의 `v<N>`과 같은 정수 ([FdsTopics.schemaVersionOf])
 * @property occurredAt 사건이 일어난 시각 (UTC)
 * @property producer 발행한 모듈 이름 (예: `fake-pg`, `detection-service`)
 */
data class EventEnvelope<T>(
    val eventId: String,
    val eventType: String,
    val schemaVersion: Int,
    val occurredAt: Instant,
    val producer: String,
    val payload: T,
) {
    companion object {
        /** 토픽 이름에서 `eventType`과 `schemaVersion`을 채워 봉투를 만든다. */
        fun <T> forTopic(
            topic: String,
            eventId: String,
            occurredAt: Instant,
            producer: String,
            payload: T,
        ): EventEnvelope<T> =
            EventEnvelope(
                eventId = eventId,
                eventType = FdsTopics.eventTypeOf(topic),
                schemaVersion = FdsTopics.schemaVersionOf(topic),
                occurredAt = occurredAt,
                producer = producer,
                payload = payload,
            )
    }
}
