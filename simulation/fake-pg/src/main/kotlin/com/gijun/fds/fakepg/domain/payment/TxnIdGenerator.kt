package com.gijun.fds.fakepg.domain.payment

import com.gijun.fds.contracts.vo.TxnId
import java.time.Clock
import kotlin.random.Random

class TxnIdGenerator(
    private val clock: Clock,
    private val random: Random,
) {
    fun next(): TxnId = TxnId(PREFIX + ulid())

    private fun ulid(): String {
        val chars = CharArray(ULID_LENGTH)
        var time = clock.millis()
        for (i in TIME_LENGTH - 1 downTo 0) {
            chars[i] = ALPHABET[(time and MASK).toInt()]
            time = time ushr BITS_PER_CHAR
        }
        for (i in TIME_LENGTH until ULID_LENGTH) {
            chars[i] = ALPHABET[random.nextInt(ALPHABET.length)]
        }
        return String(chars)
    }

    private companion object {
        const val PREFIX = "pg_"
        const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
        const val ULID_LENGTH = 26
        const val TIME_LENGTH = 10
        const val BITS_PER_CHAR = 5
        const val MASK = 0x1FL
    }
}
