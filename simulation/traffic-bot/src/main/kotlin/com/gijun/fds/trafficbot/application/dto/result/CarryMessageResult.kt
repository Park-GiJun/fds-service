package com.gijun.fds.trafficbot.application.dto.result

import java.time.Instant

data class CarryMessageResult(
    val message: String,
    val trafficBotReceivedAt: Instant,
    val fakePgReceivedAt: Instant,
    val fakePgTraceId: String?,
)
