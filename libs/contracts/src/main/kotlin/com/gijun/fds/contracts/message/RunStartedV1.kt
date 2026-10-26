package com.gijun.fds.contracts.message

import com.gijun.fds.contracts.vo.Scenario
import java.time.Instant

data class RunStartedV1(
    val runId: String,
    val seed: Long,
    val t0: Instant,
    val catchUpDays: Int,
    val catchUpTps: Int,
    val userCount: Int,
    val newUserPercent: Int,
    val eligibility: EligibilitySpecV1,
    val personas: List<PersonaSpecV1>,
    val scenarioQuantities: Map<Scenario, Int>,
    val startedAt: Instant,
)

data class EligibilitySpecV1(
    val minCount: Int,
    val minSpanDays: Int,
    val windowDays: Int,
)

data class PersonaSpecV1(
    val persona: String,
    val ratioPercent: Int,
    val medianKrw: Long,
    val sigma: Double,
    val dailyRate: Double,
    val fixedAmountsKrw: List<Long>,
)
