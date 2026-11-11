package com.gijun.fds.fakepg.domain.payment.service

import com.gijun.fds.contracts.vo.TxnId
import java.time.Clock
import kotlin.random.Random

class TxnIdGenerator(
    private val clock: Clock,
    private val random: Random,
) {
    fun next(): TxnId {
        val chars = CharArray(ULID_LENGTH)
        var time = clock.millis()
        for (i in TIME_LENGTH - 1 downTo 0) {
            chars[i] = ALPHABET[(time and MASK).toInt()]
            time = time ushr BITS
        }
        var buffer = 0L
        var bufferedBits = 0
        var index = TIME_LENGTH
        for (byte in random.nextBytes(RANDOM_BYTES)) {
            buffer = (buffer shl 8) or (byte.toLong() and 0xFF)
            bufferedBits += 8
            while (bufferedBits >= BITS) {
                bufferedBits -= BITS
                chars[index++] = ALPHABET[((buffer ushr bufferedBits) and MASK).toInt()]
            }
        }
        return TxnId(PREFIX + String(chars))
    }

    companion object {
        private const val PREFIX = "pg_"
        private const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
        private const val ULID_LENGTH = 26
        private const val TIME_LENGTH = 10
        private const val RANDOM_BYTES = 10
        private const val BITS = 5
        private const val MASK = 31L
    }
}
