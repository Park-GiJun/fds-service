package com.gijun.fds.trafficbot.id

import java.security.SecureRandom
import java.time.Clock
import java.util.Random
import java.util.UUID

/** envelope `eventId`·`runId` = UUIDv7 (naming §10, RFC 9562). 앞 48비트가 ms 시각이라 시간순으로 정렬된다. */
class EventIdGenerator(
    private val clock: Clock,
    private val random: Random = SecureRandom(),
) {
    fun next(): String {
        val mostSignificant = (clock.millis() shl 16) or VERSION_7 or (random.nextInt(1 shl 12).toLong())
        val leastSignificant = (random.nextLong() and RANDOM_62_BITS) or VARIANT_RFC
        return UUID(mostSignificant, leastSignificant).toString()
    }

    private companion object {
        const val VERSION_7 = 0x7000L
        const val RANDOM_62_BITS = 0x3FFF_FFFF_FFFF_FFFFL
        const val VARIANT_RFC = Long.MIN_VALUE // 상위 2비트 10
    }
}
