package com.gijun.fds.trafficbot.application.handler

import com.gijun.fds.trafficbot.application.dto.command.EchoMessageCommand
import com.gijun.fds.trafficbot.application.dto.result.EchoMessageResult
import com.gijun.fds.trafficbot.application.port.inbound.EchoMessageUseCase
import org.springframework.stereotype.Service

@Service
class EchoCommandHandler : EchoMessageUseCase {
    override suspend fun echoMessage(command: EchoMessageCommand): EchoMessageResult = EchoMessageResult(command.message)
}
