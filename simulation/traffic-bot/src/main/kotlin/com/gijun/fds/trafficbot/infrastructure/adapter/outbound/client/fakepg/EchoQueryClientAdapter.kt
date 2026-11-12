package com.gijun.fds.trafficbot.infrastructure.adapter.outbound.client.fakepg

import com.gijun.fds.trafficbot.application.port.outbound.client.EchoQueryClientPort
import com.gijun.fds.trafficbot.application.port.outbound.client.FakePgEchoReply
import com.gijun.fds.trafficbot.shared.domain.exception.FakePgUnavailableException
import org.springframework.stereotype.Component
import org.springframework.web.reactive.function.client.WebClientException

@Component
class EchoQueryClientAdapter(
    private val fakePgHttpClient: FakePgHttpClient,
) : EchoQueryClientPort {
    override suspend fun echoAtFakePg(message: String): FakePgEchoReply {
        val response =
            try {
                fakePgHttpClient.echo(FakePgEchoRequest(message))
            } catch (e: WebClientException) {
                throw FakePgUnavailableException(e::class.simpleName ?: "WebClientException", e)
            }
        val data = checkNotNull(response.data) { "fake-pg 응답에 data 가 없다: error=${response.error}" }
        return FakePgEchoReply(
            message = data.message,
            receivedAt = data.fakePgReceivedAt,
            traceId = data.traceId,
        )
    }
}
