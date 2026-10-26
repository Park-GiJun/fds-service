package com.gijun.fds.trafficbot.infrastructure.client.fakepg

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.trafficbot.infrastructure.client.fakepg.v1.PaymentRequest
import com.gijun.fds.trafficbot.infrastructure.client.fakepg.v1.PaymentResponse
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.jackson3.JacksonConverter
import java.util.UUID

class FakePgClient(
    engine: HttpClientEngine,
    private val settings: Settings,
) : AutoCloseable {
    data class Settings(
        val baseUrl: String,
        val requestTimeoutMs: Long,
    ) {
        init {
            require(baseUrl.startsWith("http://") || baseUrl.startsWith("https://")) { "fake-pg 주소에 스킴이 없다: $baseUrl" }
            require(requestTimeoutMs > 0) { "fake-pg 요청 timeout 은 0보다 커야 한다: $requestTimeoutMs" }
        }
    }

    private val http =
        HttpClient(engine) {
            expectSuccess = true
            install(HttpTimeout) {
                requestTimeoutMillis = settings.requestTimeoutMs
            }
            install(ContentNegotiation) {
                register(ContentType.Application.Json, JacksonConverter(ContractJson.mapper))
            }
        }

    suspend fun authorize(
        idempotencyKey: UUID,
        request: PaymentRequest,
    ): PaymentResponse =
        http
            .post("${settings.baseUrl.trimEnd('/')}/v1/payments") {
                header(IDEMPOTENCY_KEY, idempotencyKey.toString())
                contentType(ContentType.Application.Json)
                setBody(request)
            }.body()

    override fun close() {
        http.close()
    }

    private companion object {
        const val IDEMPOTENCY_KEY = "Idempotency-Key"
    }
}
