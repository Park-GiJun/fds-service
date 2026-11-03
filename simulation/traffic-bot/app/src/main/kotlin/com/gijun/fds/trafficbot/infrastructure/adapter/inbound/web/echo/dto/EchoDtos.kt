package com.gijun.fds.trafficbot.infrastructure.adapter.inbound.web.echo.dto

import com.gijun.fds.trafficbot.application.dto.command.EchoMessageCommand
import com.gijun.fds.trafficbot.application.dto.result.EchoMessageResult

data class EchoMessageRequest(
    val message: String,
) {
    fun toCommand(): EchoMessageCommand = EchoMessageCommand(message)
}

data class EchoMessageResponse(
    val message: String,
) {
    companion object {
        fun from(result: EchoMessageResult): EchoMessageResponse = EchoMessageResponse(result.message)
    }
}
