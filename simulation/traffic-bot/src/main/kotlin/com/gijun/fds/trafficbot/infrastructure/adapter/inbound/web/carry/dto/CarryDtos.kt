package com.gijun.fds.trafficbot.infrastructure.adapter.inbound.web.carry.dto

import com.gijun.fds.trafficbot.application.dto.command.CarryMessageCommand
import com.gijun.fds.trafficbot.application.dto.result.CarryMessageResult
import java.time.Instant

data class CarryMessageRequest(
    val message: String,
) {
    fun toCommand(): CarryMessageCommand = CarryMessageCommand(message)
}

data class CarryMessageResponse(
    val message: String,
    val trafficBotReceivedAt: Instant,
    val trafficBotTraceId: String?,
    val fakePgReceivedAt: Instant,
    val fakePgTraceId: String?,
) {
    companion object {
        fun from(
            result: CarryMessageResult,
            trafficBotTraceId: String?,
        ): CarryMessageResponse =
            CarryMessageResponse(
                message = result.message,
                trafficBotReceivedAt = result.trafficBotReceivedAt,
                trafficBotTraceId = trafficBotTraceId,
                fakePgReceivedAt = result.fakePgReceivedAt,
                fakePgTraceId = result.fakePgTraceId,
            )
    }
}
