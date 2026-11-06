package com.gijun.fds.trafficbot.application.port.outbound.client

import java.time.Instant

data class FakePgEchoReply(
    val message: String,
    val receivedAt: Instant,
    val traceId: String?,
)

interface EchoQueryClientPort {
    suspend fun echoAtFakePg(message: String): FakePgEchoReply
}
