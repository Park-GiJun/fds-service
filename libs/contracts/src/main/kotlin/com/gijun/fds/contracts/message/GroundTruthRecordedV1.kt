package com.gijun.fds.contracts.message

import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.contracts.vo.SimulationPhase
import com.gijun.fds.contracts.vo.TxnId

/**
 * `sim.ground-truth.recorded.v1` 페이로드 (F001 §7.4, SIM001 §7.3). 발행자: traffic-bot, key: `userId`.
 *
 * `NORMAL`을 포함한 **모든 승인 거래**에 대해 하나씩 발행한다. 봇은 fake-pg 의 승인 응답(200)을 받은 뒤에 발행한다 (SIM001 §4.2).
 * **FDS 서비스는 이 토픽을 구독하지 않는다** (CLAUDE.md 불변식 7). quality-report 만 읽는다.
 *
 * @property runId 봇 실행 1회의 식별자 (UUIDv7). 토픽에 여러 실행이 섞이므로 리포트가 이 값으로 거른다
 * @property expectedAnomaly 이 거래를 FDS 가 이상으로 잡아야 하는가 ([Scenario.isExpectedAnomaly])
 */
data class GroundTruthRecordedV1(
    val runId: String,
    val phase: SimulationPhase,
    val txnId: TxnId,
    val scenario: Scenario,
    val expectedAnomaly: Boolean,
)
