package com.gijun.fds.console.format

object Format {
    private val INSTANT = Regex("""^(\d{4}-\d{2}-\d{2})T(\d{2}:\d{2}:\d{2})(\.\d+)?Z$""")

    fun instant(value: String): String {
        val match = INSTANT.matchEntire(value) ?: return value
        val (date, time, fraction) = match.destructured
        return "$date $time${fraction.take(4)} UTC"
    }

    fun traceId(value: String?): String = value?.takeIf { it.isNotBlank() } ?: "-"

    fun count(value: Long): String =
        value
            .toString()
            .reversed()
            .chunked(3)
            .joinToString(",")
            .reversed()
            .replace("-,", "-")

    fun percent(
        done: Long,
        total: Long,
    ): Int {
        if (total <= 0) return 0
        return ((done.coerceIn(0, total) * 100) / total).toInt()
    }
}
