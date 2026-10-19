package com.gijun.fds.trafficbot.id

import com.gijun.fds.trafficbot.generation.SeedStreams
import java.util.UUID

/**
 * fake-pg 결제 요청의 `Idempotency-Key` (naming §10: UUID). 난수가 아니라 **(실행, 사용자, 사용자 내 순번)** 에서 결정적으로 만든다.
 *
 * - 같은 결제의 재시도는 같은 키를 쓴다 (SIM001 §6.1). 키가 결제 초안에 고정되므로 재시도 경로가 키를 새로 만들 일이 없다.
 * - `runId`를 섞는다. seed 만으로 만들면 같은 seed 의 두 번째 실행이 fake-pg 원장에서 첫 실행의 `PUBLISHED`를 만나
 *   새 이벤트 없이 옛 `txnId`를 돌려받는다 (fake-pg DB 는 실행 사이에 지우지 않는다, SIM001 §7.5 R1).
 *   키는 FDS 가 보지 않는 값이라 거래열 재현성(§2.3)에는 영향이 없다.
 */
class IdempotencyKeyGenerator(
    seed: Long,
    runId: String,
) {
    private val salt: Long = SeedStreams.mix(seed, UUID.fromString(runId).leastSignificantBits)

    fun keyOf(
        userIndex: Int,
        ordinal: Long,
    ): UUID {
        val high = SeedStreams.mix(salt, userIndex.toLong())
        val low = SeedStreams.mix(high, ordinal)
        // RFC 9562 version 4 / variant 10 비트를 세운다. 값은 결정적이지만 형식은 일반 UUID 와 같다.
        return UUID((high and VERSION_MASK.inv()) or VERSION_4, (low and VARIANT_MASK.inv()) or VARIANT_RFC)
    }

    private companion object {
        const val VERSION_MASK = 0xF000L
        const val VERSION_4 = 0x4000L
        const val VARIANT_MASK = Long.MIN_VALUE or 0x4000_0000_0000_0000L
        const val VARIANT_RFC = Long.MIN_VALUE
    }
}
