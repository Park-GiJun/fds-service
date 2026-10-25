package com.gijun.fds.contracts.message

import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.contracts.vo.SimulationPhase
import com.gijun.fds.contracts.vo.TxnId

data class GroundTruthRecordedV1(
    val runId: String,
    val phase: SimulationPhase,
    val txnId: TxnId,
    val scenario: Scenario,
    val expectedAnomaly: Boolean,
)
