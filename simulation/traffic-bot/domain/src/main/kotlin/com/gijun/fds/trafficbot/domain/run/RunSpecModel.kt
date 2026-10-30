package com.gijun.fds.trafficbot.domain.run

import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.trafficbot.domain.persona.PersonaSpecModel
import com.gijun.fds.trafficbot.domain.user.EligibilityRule
import java.time.Instant
import java.util.UUID

data class RunSpecModel(
    val runId: UUID,
    val seed: Long,
    val t0: Instant,
    val startedAt: Instant,
    val catchUpDays: Int,
    val catchUpTps: Int,
    val userCount: Int,
    val newUserPercent: Int,
    val personas: List<PersonaSpecModel>,
    val scenarioQuantities: Map<Scenario, Int>,
    val eligibility: EligibilityRule,
)
