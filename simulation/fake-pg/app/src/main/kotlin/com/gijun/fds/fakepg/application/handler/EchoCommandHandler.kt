package com.gijun.fds.fakepg.application.handler

import com.gijun.fds.fakepg.application.dto.command.EchoMessageCommand
import com.gijun.fds.fakepg.application.dto.result.EchoMessageResult
import com.gijun.fds.fakepg.application.port.inbound.EchoMessageUseCase
import java.time.Clock
import org.springframework.stereotype.Service

@Service
class EchoCommandHandler(
    private val clock: Clock,
) : EchoMessageUseCase {
    override suspend fun echoMessage(command: EchoMessageCommand): EchoMessageResult =
        EchoMessageResult(
            message = command.message,
            receivedAt = clock.instant(),
        )
}
