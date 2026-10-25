package com.gijun.fds.contracts

import java.time.Instant

data class EventEnvelope<T>(
    val eventId: String,
    val eventType: String,
    val schemaVersion: Int,
    val occurredAt: Instant,
    val producer: String,
    val payload: T,
) {
    companion object {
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
