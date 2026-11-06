package com.gijun.fds.fakepg.application.port.inbound

import com.gijun.fds.fakepg.application.dto.command.EchoMessageCommand
import com.gijun.fds.fakepg.application.dto.result.EchoMessageResult

interface EchoMessageUseCase {
    suspend fun echoMessage(command: EchoMessageCommand): EchoMessageResult
}
