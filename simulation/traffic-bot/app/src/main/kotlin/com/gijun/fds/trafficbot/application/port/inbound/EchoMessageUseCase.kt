package com.gijun.fds.trafficbot.application.port.inbound

import com.gijun.fds.trafficbot.application.dto.command.EchoMessageCommand
import com.gijun.fds.trafficbot.application.dto.result.EchoMessageResult

interface EchoMessageUseCase {
    suspend fun echoMessage(command: EchoMessageCommand): EchoMessageResult
}
