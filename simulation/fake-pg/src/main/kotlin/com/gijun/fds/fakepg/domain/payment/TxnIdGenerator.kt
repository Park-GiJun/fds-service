package com.gijun.fds.fakepg.domain.payment

import com.gijun.fds.contracts.vo.TxnId
import java.time.Clock
import kotlin.random.Random

/**
 * `txnId`(`pg_<ULID>`, naming §10)를 만든다. ULID 는 48비트 ms 시각 + 80비트 난수를 Crockford base32 26자로 쓴 것이다.
 * 라이브러리 없이 둔다 (SIM001 §6.1 구현 규칙). 실행마다 달라도 되므로 seed 재현 대상이 아니다.
 *
 * 같은 ms 안에서는 난수 부분이 정렬 순서를 정하지 않는다 (단조 증가 ULID 가 아니다). FDS 는 txnId 를 불투명 문자열로 다룬다.
 */
class TxnIdGenerator(
    private val clock: Clock,
    private val random: Random,
) {
    fun next(): TxnId = TxnId(PREFIX + ulid())

    private fun ulid(): String {
        val chars = CharArray(ULID_LENGTH)
        var time = clock.millis()
        // 시각 10자: 50비트 자리에 48비트 시각을 뒤에서부터 채운다
        for (i in TIME_LENGTH - 1 downTo 0) {
            chars[i] = ALPHABET[(time and MASK).toInt()]
            time = time ushr BITS_PER_CHAR
        }
        // 난수 16자 = 80비트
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
