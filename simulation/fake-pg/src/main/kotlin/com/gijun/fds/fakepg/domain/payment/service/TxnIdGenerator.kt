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
        var millis = clock.millis()
        for (i in TIME_LENGTH - 1 downTo 0) {
            chars[i] = ALPHABET[(millis % BASE).toInt()]
            millis /= BASE
        }
        for (i in TIME_LENGTH until ULID_LENGTH) {
            chars[i] = ALPHABET[random.nextInt(BASE.toInt())]
        }
        return TxnId(PREFIX + String(chars))
    }

    private companion object {
        const val PREFIX = "pg_"
        const val ALPHABET = "0123456789ABCDEFGHJKMNPQRSTVWXYZ"
        const val BASE = 32L
        const val TIME_LENGTH = 10
        const val ULID_LENGTH = 26
    }
}
