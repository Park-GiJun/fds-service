package com.gijun.fds.trafficbot.infrastructure.adapter.outbound.client.fakepg

import com.gijun.fds.shared.web.ApiResponse
import java.time.Instant
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.service.annotation.PostExchange

data class FakePgEchoRequest(
    val message: String,
)

data class FakePgEchoResponse(
    val message: String,
    val fakePgReceivedAt: Instant,
    val traceId: String?,
)

interface FakePgHttpClient {
    @PostExchange("/v1/echo")
    suspend fun echo(
        @RequestBody request: FakePgEchoRequest,
    ): ApiResponse<FakePgEchoResponse>
}
