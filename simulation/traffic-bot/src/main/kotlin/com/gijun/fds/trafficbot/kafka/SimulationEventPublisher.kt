package com.gijun.fds.trafficbot.kafka

import com.gijun.fds.contracts.message.GroundTruthRecordedV1
import com.gijun.fds.contracts.message.RunStartedV1
import com.gijun.fds.contracts.vo.UserId

/** 봇이 내보내는 시뮬레이션 이벤트. 두 메서드 모두 **브로커 ack 를 받을 때까지** 돌아오지 않는다. */
interface SimulationEventPublisher {
    /** `sim.run.started.v1` (key = `runId`, SIM001 §5.3). 첫 결제보다 먼저 발행한다. */
    suspend fun publishRunStarted(event: RunStartedV1)

    /** `sim.ground-truth.recorded.v1` (key = `userId`, F001 §7.4). fake-pg 승인 응답(200) 뒤에만 발행한다 (SIM001 §4.2). */
    suspend fun publishGroundTruthRecorded(
        userId: UserId,
        event: GroundTruthRecordedV1,
    )
}
