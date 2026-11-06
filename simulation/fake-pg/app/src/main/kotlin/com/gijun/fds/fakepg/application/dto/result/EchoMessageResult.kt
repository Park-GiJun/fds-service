package com.gijun.fds.fakepg.application.dto.result

import java.time.Instant

data class EchoMessageResult(
    val message: String,
    val receivedAt: Instant,
)
