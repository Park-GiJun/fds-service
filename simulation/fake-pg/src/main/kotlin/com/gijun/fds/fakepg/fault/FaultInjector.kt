package com.gijun.fds.fakepg.fault

import java.util.concurrent.atomic.AtomicReference
import kotlin.math.ln
import kotlin.math.roundToLong
import kotlin.random.Random

/**
 * 장애 주입 판정 (SIM001 §6.2). 설정은 [AtomicReference]로 통째로 바꾸고, 판정마다 한 번만 읽는다.
 *
 * 난수는 주입받는다 — 테스트가 결과를 고정할 수 있게. 장애 주입은 동시성 때문에 seed 로 재현되지 않는다 (SIM001 §6.3).
 */
class FaultInjector(
    private val random: Random,
) {
    private val current = AtomicReference(FaultSettings.OFF)

    fun settings(): FaultSettings = current.get()

    fun replace(settings: FaultSettings) {
        current.set(settings)
    }

    /** 승인 판정 대신 거절할지. */
    fun shouldDecline(): Boolean = hits(current.get().declineRate)

    /** 같은 envelope 를 두 번 발행할지. */
    fun shouldDuplicate(): Boolean = hits(current.get().duplicateRate)

    /** 순서 뒤바뀜에 걸리면 발행을 늦출 시간(ms), 아니면 `null`. */
    fun reorderDelayMs(): Long? {
        val reorder = current.get().reorder
        return if (hits(reorder.rate)) reorder.delayMs else null
    }

    /** 응답 직전에 넣을 지연(ms). */
    fun responseDelayMs(): Long {
        val latency = current.get().latency
        return when (latency.distribution) {
            LatencyDistribution.NONE -> 0

            LatencyDistribution.FIXED -> latency.meanMs

            // 역변환: -mean · ln(1 − U), U ∈ [0, 1)
            LatencyDistribution.EXPONENTIAL -> (-latency.meanMs * ln(1.0 - nextDouble())).roundToLong()
        }
    }

    // 비율 0 은 난수를 뽑지 않는다. nextDouble() 은 [0, 1) 이라 비율 1 은 항상 걸린다.
    private fun hits(rate: Double): Boolean = rate > 0.0 && nextDouble() < rate

    // seed 를 준 Random 은 스레드 안전하지 않다.
    private fun nextDouble(): Double = synchronized(random) { random.nextDouble() }
}
