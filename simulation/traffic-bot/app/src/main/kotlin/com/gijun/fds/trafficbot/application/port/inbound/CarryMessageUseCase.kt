package com.gijun.fds.trafficbot.application.port.inbound

import com.gijun.fds.trafficbot.application.dto.command.CarryMessageCommand
import com.gijun.fds.trafficbot.application.dto.result.CarryMessageResult

interface CarryMessageUseCase {
    suspend fun carryMessage(command: CarryMessageCommand): CarryMessageResult
}
