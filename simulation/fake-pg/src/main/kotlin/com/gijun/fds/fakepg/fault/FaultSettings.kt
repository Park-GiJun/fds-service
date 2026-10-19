package com.gijun.fds.fakepg.fault

/**
 * 런타임 장애 주입 설정 (SIM001 §6.2 · §6.3). 바꿀 때는 통째로 갈아 끼운다 — 한 요청이 설정 절반씩 섞어 읽지 않게.
 * **기본값은 전부 꺼짐**이다. 품질 실행은 장애를 끄고 돌린다.
 *
 * @property declineRate 승인 판정 대신 거절할 비율 [0, 1]
 * @property duplicateRate 같은 envelope 를 두 번 발행할 비율 [0, 1]
 */
data class FaultSettings(
    val latency: LatencyFault,
    val declineRate: Double,
    val duplicateRate: Double,
    val reorder: ReorderFault,
) {
    init {
        requireRate("declineRate", declineRate)
        requireRate("duplicateRate", duplicateRate)
    }

    /** 하나라도 동작에 영향을 주면 `true`. 봇이 실행 명세의 `faultsEnabled`로 남긴다 (SIM001 §6.3). */
    val anyEnabled: Boolean
        get() = latency.isEnabled || declineRate > 0.0 || duplicateRate > 0.0 || reorder.isEnabled

    companion object {
        val OFF =
            FaultSettings(
                latency = LatencyFault(LatencyDistribution.NONE, meanMs = 0),
                declineRate = 0.0,
                duplicateRate = 0.0,
                reorder = ReorderFault(rate = 0.0, delayMs = 0),
            )
    }
}

/** 응답 지연. 처리를 마친 뒤 응답 직전에 넣는다 (SIM001 §6.2). */
data class LatencyFault(
    val distribution: LatencyDistribution,
    val meanMs: Long,
) {
    init {
        require(meanMs >= 0) { "latency.meanMs 는 0 이상이어야 한다: $meanMs" }
    }

    // 평균 0 ms 는 분포와 상관없이 지연이 없다.
    val isEnabled: Boolean get() = distribution != LatencyDistribution.NONE && meanMs > 0
}

enum class LatencyDistribution {
    NONE,

    /** 항상 meanMs. */
    FIXED,

    /** 평균이 meanMs 인 지수 분포. */
    EXPONENTIAL,
}

/**
 * 사용자 내 순서 뒤바뀜. 걸린 결제는 ack 전에 200 을 돌려주고 [delayMs] 뒤에 발행한다 (SIM001 §6.2).
 * 지연이 0 이어도 "ack 후 200"이 깨지므로 [rate]가 0 보다 크면 켜진 것으로 본다.
 */
data class ReorderFault(
    val rate: Double,
    val delayMs: Long,
) {
    init {
        requireRate("reorder.rate", rate)
        require(delayMs >= 0) { "reorder.delayMs 는 0 이상이어야 한다: $delayMs" }
    }

    val isEnabled: Boolean get() = rate > 0.0
}

// NaN 은 범위 검사에 걸린다.
private fun requireRate(
    name: String,
    rate: Double,
) {
    require(rate in 0.0..1.0) { "$name 은 0 이상 1 이하여야 한다: $rate" }
}
