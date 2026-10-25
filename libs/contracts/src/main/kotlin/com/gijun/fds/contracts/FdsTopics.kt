package com.gijun.fds.contracts

object FdsTopics {
    const val TRANSACTION_AUTHORIZED_V1 = "payment.transaction.authorized.v1"

    const val ALERT_RAISED_V1 = "fds.alert.raised.v1"

    const val ALERT_CASE_LABELED_V1 = "fds.alert-case.labeled.v1"

    const val GROUND_TRUTH_RECORDED_V1 = "sim.ground-truth.recorded.v1"

    const val RUN_STARTED_V1 = "sim.run.started.v1"

    const val DLT_SUFFIX = ".DLT"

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

    fun eventTypeOf(topic: String): String = requireVersioned(topic).groupValues[1]

    fun schemaVersionOf(topic: String): Int = requireVersioned(topic).groupValues[2].toInt()

    private fun requireVersioned(topic: String): MatchResult =
        requireNotNull(VERSIONED.matchEntire(topic)) { "토픽 이름이 `<context>.<subject>.<event>.v<N>` 형식이 아니다: $topic" }
}
