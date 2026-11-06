package com.gijun.fds.fakepg.application.handler

import com.gijun.fds.fakepg.application.dto.command.EchoMessageCommand
import com.gijun.fds.fakepg.application.dto.result.EchoMessageResult
import com.gijun.fds.fakepg.application.port.inbound.EchoMessageUseCase
import io.github.oshai.kotlinlogging.KotlinLogging
import java.time.Clock
import org.springframework.stereotype.Service

private val log = KotlinLogging.logger {}

@Service
class EchoCommandHandler(
    private val clock: Clock,
) : EchoMessageUseCase {
    override suspend fun echoMessage(command: EchoMessageCommand): EchoMessageResult {
        val receivedAt = clock.instant()
        log.info { "echo 수신 messageLength=${command.message.length} receivedAt=$receivedAt" }
        return EchoMessageResult(
            message = command.message,
            receivedAt = receivedAt,
        )
    }
}
