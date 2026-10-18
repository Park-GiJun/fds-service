package com.gijun.fds.contracts

/**
 * FDS가 주고받는 Kafka 토픽 이름과 파티션 수 (naming §5).
 *
 * 토픽 이름은 `<context>.<subject>.<event>.v<N>`이다. 파티션 수는 **처음 정한 값을 바꾸지 않는다.**
 * 늘리면 `hash(userId) % N`이 바뀌어 같은 사용자의 이벤트 순서가 깨진다 (ADR-0008). 바꿔야 하면 `v{N+1}` 토픽으로 옮긴다.
 * `infra/kafka/create-topics.sh`의 값과 같아야 하고, 서비스는 기동할 때 이 값으로 실제 토픽을 검증한다.
 */
object FdsTopics {
    /** fake-pg → detection-service. key = `userId`. */
    const val TRANSACTION_AUTHORIZED_V1 = "payment.transaction.authorized.v1"

    /** detection-service → alert-service. key = `userId`. */
    const val ALERT_RAISED_V1 = "fds.alert.raised.v1"

    /** alert-service → detection-service. key = `userId`. outbox 로 발행한다 (F001 §7.3). */
    const val ALERT_CASE_LABELED_V1 = "fds.alert-case.labeled.v1"

    /** traffic-bot → quality-report. **FDS 서비스는 구독하지 않는다** (CLAUDE.md 불변식 7). key = `userId`. */
    const val GROUND_TRUTH_RECORDED_V1 = "sim.ground-truth.recorded.v1"

    /** traffic-bot → quality-report. 실행 명세 (SIM001 §5.3). key = `runId`. */
    const val RUN_STARTED_V1 = "sim.run.started.v1"

    /** spring-kafka 기본 DLT 접미사. DLT 는 원본과 같은 파티션 수로 만든다. */
    const val DLT_SUFFIX = ".DLT"

    /** 토픽별 파티션 수. `create-topics.sh`와 같아야 한다. */
    val PARTITIONS: Map<String, Int> =
        mapOf(
            TRANSACTION_AUTHORIZED_V1 to 12,
            ALERT_RAISED_V1 to 6,
            ALERT_CASE_LABELED_V1 to 3,
            GROUND_TRUTH_RECORDED_V1 to 6,
            RUN_STARTED_V1 to 1,
        )

    private val VERSIONED = Regex("""^(.+)\.v(\d+)$""")

    fun dltOf(topic: String): String = topic + DLT_SUFFIX

    /** envelope 의 `eventType`: 토픽 이름에서 `.v<N>`을 뺀 것 (naming §5). */
    fun eventTypeOf(topic: String): String = requireVersioned(topic).groupValues[1]

    /** envelope 의 `schemaVersion`: 토픽의 `v<N>`과 같은 정수 (naming §5). */
    fun schemaVersionOf(topic: String): Int = requireVersioned(topic).groupValues[2].toInt()

    private fun requireVersioned(topic: String): MatchResult =
        requireNotNull(VERSIONED.matchEntire(topic)) { "토픽 이름이 `<context>.<subject>.<event>.v<N>` 형식이 아니다: $topic" }
}
