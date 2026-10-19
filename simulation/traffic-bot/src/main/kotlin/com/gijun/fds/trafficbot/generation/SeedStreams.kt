package com.gijun.fds.trafficbot.generation

import kotlin.random.Random

/**
 * 실행 `seed`에서 서로 독립인 난수열을 뽑는다 (SIM001 §2.3).
 *
 * 난수열을 하나만 쓰면 동시성·응답 순서에 따라 소비 순서가 바뀌어 같은 seed 라도 거래열이 달라진다.
 * 그래서 용도마다(주입 계획, 사용자마다, 실시간) 따로 만든다. 각 난수열은 한 코루틴만 소비한다.
 */
object SeedStreams {
    private const val PLAN_STREAM = -1L
    private const val REALTIME_STREAM = -2L

    /** 사용자 구성과 주입 계획. 실행 시작 때 트래픽보다 먼저 한 번 소비한다 (§4.1). */
    fun plan(seed: Long): Random = Random(mix(seed, PLAN_STREAM))

    /** 사용자 한 명의 거래 시각·금액·가맹점. 그 사용자 거래열이 다른 사용자와 무관하게 정해진다. */
    fun user(
        seed: Long,
        userIndex: Int,
    ): Random = Random(mix(seed, userIndex.toLong()))

    /** 실시간 구간의 사용자 선택·즉석 주입. 재현 대상이 아니다 (§2.3). */
    fun realtime(seed: Long): Random = Random(mix(seed, REALTIME_STREAM))

    /** SplitMix64 의 finalizer. 가까운 입력(사용자 번호 0, 1, 2 …)을 서로 멀리 떨어진 seed 로 흩는다. */
    fun mix(
        seed: Long,
        stream: Long,
    ): Long {
        var z = seed + GOLDEN_GAMMA * (stream + 1)
        z = (z xor (z ushr 30)) * MIX_1
        z = (z xor (z ushr 27)) * MIX_2
        return z xor (z ushr 31)
    }

    private const val GOLDEN_GAMMA = -0x61c8864680b583ebL
    private const val MIX_1 = -0x40a7b892e31b1a47L
    private const val MIX_2 = -0x6b2fb644ecceee15L
}
