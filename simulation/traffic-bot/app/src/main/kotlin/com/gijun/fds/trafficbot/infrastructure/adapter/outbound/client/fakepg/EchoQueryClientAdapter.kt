package com.gijun.fds.trafficbot.infrastructure.adapter.outbound.client.fakepg

import com.gijun.fds.trafficbot.application.port.outbound.client.EchoQueryClientPort
import com.gijun.fds.trafficbot.application.port.outbound.client.FakePgEchoReply
import org.springframework.stereotype.Component

@Component
class EchoQueryClientAdapter(
    private val fakePgHttpClient: FakePgHttpClient,
) : EchoQueryClientPort {
    override suspend fun echoAtFakePg(message: String): FakePgEchoReply {
        val response = fakePgHttpClient.echo(FakePgEchoRequest(message))
        val data = checkNotNull(response.data) { "fake-pg 응답에 data 가 없다: error=${response.error}" }
        return FakePgEchoReply(
            message = data.message,
            receivedAt = data.fakePgReceivedAt,
            traceId = data.traceId,
        )
    }
}
