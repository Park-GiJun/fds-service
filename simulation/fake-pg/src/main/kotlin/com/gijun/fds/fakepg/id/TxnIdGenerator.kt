package com.gijun.fds.fakepg.id

import com.gijun.fds.contracts.vo.TxnId
import java.math.BigInteger
import java.security.SecureRandom
import java.time.Clock
import java.util.Random

/** `txnId` = `pg_<ULID>` (naming §10). ULID = 48비트 ms 시각 + 80비트 난수, Crockford base32 26자. */
class TxnIdGenerator(
    private val clock: Clock,
    private val random: Random = SecureRandom(),
) {
    fun next(): TxnId {
        val bytes = ByteArray(ULID_BYTES)
        val millis = clock.millis()
        for (i in 0 until TIME_BYTES) {
            bytes[i] = (millis ushr (8 * (TIME_BYTES - 1 - i))).toByte()
        }
        val randomPart = ByteArray(ULID_BYTES - TIME_BYTES).also(random::nextBytes)
        randomPart.copyInto(bytes, destinationOffset = TIME_BYTES)

        // 128비트를 base32 로 쓰면 26자(130비트)가 되고 맨 앞 2비트는 0 이다.
        val digits = BigInteger(1, bytes).toString(RADIX).padStart(ULID_LENGTH, '0')
        return TxnId(PREFIX + digits.map { CROCKFORD[Character.digit(it, RADIX)] }.joinToString(""))
    }

    private companion object {
        const val PREFIX = "pg_"
        const val ULID_BYTES = 16
        const val TIME_BYTES = 6
        const val ULID_LENGTH = 26
        const val RADIX = 32
        const val CROCKFORD = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
    }
}
