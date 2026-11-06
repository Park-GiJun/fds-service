package com.gijun.fds.fakepg.infrastructure.adapter.inbound.web.echo.dto

import com.gijun.fds.fakepg.application.dto.command.EchoMessageCommand
import com.gijun.fds.fakepg.application.dto.result.EchoMessageResult
import java.time.Instant

data class EchoMessageRequest(
    val message: String,
) {
    fun toCommand(): EchoMessageCommand = EchoMessageCommand(message)
}

data class EchoMessageResponse(
    val message: String,
    val fakePgReceivedAt: Instant,
    val traceId: String?,
) {
    companion object {
        fun from(
            result: EchoMessageResult,
            traceId: String?,
        ): EchoMessageResponse = EchoMessageResponse(result.message, result.receivedAt, traceId)
    }
}
