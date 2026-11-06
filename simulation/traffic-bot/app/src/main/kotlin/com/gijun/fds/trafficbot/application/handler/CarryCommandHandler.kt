package com.gijun.fds.trafficbot.application.handler

import com.gijun.fds.trafficbot.application.dto.command.CarryMessageCommand
import com.gijun.fds.trafficbot.application.dto.result.CarryMessageResult
import com.gijun.fds.trafficbot.application.port.inbound.CarryMessageUseCase
import com.gijun.fds.trafficbot.application.port.outbound.client.EchoQueryClientPort
import java.time.Clock
import org.springframework.stereotype.Service

@Service
class CarryCommandHandler(
    private val echoQueryClientPort: EchoQueryClientPort,
    private val clock: Clock,
) : CarryMessageUseCase {
    override suspend fun carryMessage(command: CarryMessageCommand): CarryMessageResult {
        val receivedAt = clock.instant()
        val reply = echoQueryClientPort.echoAtFakePg(command.message)
        return CarryMessageResult(
            message = reply.message,
            trafficBotReceivedAt = receivedAt,
            fakePgReceivedAt = reply.receivedAt,
            fakePgTraceId = reply.traceId,
        )
    }
}
