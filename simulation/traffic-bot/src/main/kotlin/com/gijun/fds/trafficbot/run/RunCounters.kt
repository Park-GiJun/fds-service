package com.gijun.fds.trafficbot.run

import com.gijun.fds.contracts.vo.Scenario
import java.util.concurrent.atomic.AtomicLong

/** 실행 진행 카운터. 작업자 여럿이 동시에 올리고 제어 API 가 읽는다. */
class RunCounters {
    private val sent = AtomicLong()
    private val approved = AtomicLong()
    private val declined = AtomicLong()
    private val failed = AtomicLong()
    private val groundTruthPublished = AtomicLong()
    private val approvedByScenario = Scenario.entries.associateWith { AtomicLong() }

    fun recordSent() {
        sent.incrementAndGet()
    }

    fun recordApproved(scenario: Scenario) {
        approved.incrementAndGet()
        approvedByScenario.getValue(scenario).incrementAndGet()
    }

    fun recordDeclined() {
        declined.incrementAndGet()
    }

    fun recordFailed() {
        failed.incrementAndGet()
    }

    fun recordGroundTruthPublished() {
        groundTruthPublished.incrementAndGet()
    }

    fun snapshot(): RunCountersSnapshot =
        RunCountersSnapshot(
            sent = sent.get(),
            approved = approved.get(),
            declined = declined.get(),
            failed = failed.get(),
            groundTruthPublished = groundTruthPublished.get(),
            approvedByScenario = approvedByScenario.mapValues { (_, count) -> count.get() },
        )
}

data class RunCountersSnapshot(
    val sent: Long,
    val approved: Long,
    val declined: Long,
    val failed: Long,
    val groundTruthPublished: Long,
    val approvedByScenario: Map<Scenario, Long>,
)
