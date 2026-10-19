package com.gijun.fds.trafficbot.generation

/**
 * 사용자 한 명의 승인 거래 표본 `(approvedAt, amount)` (시각순). 자격·최근 최대치 계산에만 쓰고 윈도우 밖 표본은 버린다.
 *
 * 1만 명 × 90일 표본을 메모리에 들고 있으므로(`mem_limit` 512m) 객체 대신 원형 `LongArray` 두 개로 둔다.
 * 한 사용자의 기록은 그 사용자를 맡은 작업자 하나만 읽고 쓴다 (SIM001 §2.5). 동기화하지 않는다.
 */
class ApprovedHistory {
    private var approvedAtMillis = LongArray(INITIAL_CAPACITY)
    private var amounts = LongArray(INITIAL_CAPACITY)
    private var head = 0

    var size: Int = 0
        private set

    fun append(
        approvedAtMillis: Long,
        amount: Long,
    ) {
        if (size == this.approvedAtMillis.size) grow()
        val index = (head + size) % this.approvedAtMillis.size
        this.approvedAtMillis[index] = approvedAtMillis
        amounts[index] = amount
        size++
    }

    /** [cutoffMillis]보다 이른 표본을 버린다. 표본은 시각순이므로 앞에서부터 지운다. */
    fun pruneBefore(cutoffMillis: Long) {
        while (size > 0 && approvedAtMillis[head] < cutoffMillis) {
            head = (head + 1) % approvedAtMillis.size
            size--
        }
    }

    fun oldestAtMillis(): Long? = if (size == 0) null else approvedAtMillis[head]

    fun maxAmount(): Long? {
        if (size == 0) return null
        var max = Long.MIN_VALUE
        for (offset in 0 until size) max = maxOf(max, amounts[(head + offset) % amounts.size])
        return max
    }

    private fun grow() {
        val capacity = approvedAtMillis.size * 2
        val newTimes = LongArray(capacity)
        val newAmounts = LongArray(capacity)
        for (offset in 0 until size) {
            newTimes[offset] = approvedAtMillis[(head + offset) % approvedAtMillis.size]
            newAmounts[offset] = amounts[(head + offset) % amounts.size]
        }
        approvedAtMillis = newTimes
        amounts = newAmounts
        head = 0
    }

    private companion object {
        const val INITIAL_CAPACITY = 8
    }
}
