package com.gijun.fds.trafficbot.domain.payment

import com.gijun.fds.contracts.vo.UserId
import java.util.UUID

class IdempotencyKeys(
    private val seed: Long,
    private val runId: UUID,
) {
    fun of(
        userId: UserId,
        sequence: Long,
    ): UUID {
        require(sequence >= 0) { "사용자 내 순번은 0 이상이어야 한다: $sequence" }
        return UUID.nameUUIDFromBytes("$seed:$runId:${userId.value}:$sequence".toByteArray(Charsets.UTF_8))
    }
}
