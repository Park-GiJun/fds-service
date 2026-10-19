package com.gijun.fds.trafficbot.payment

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.trafficbot.config.TrafficBotSettings.FakePgSettings
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.defaultRequest
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import java.io.IOException
import java.time.Instant
import java.util.UUID
import kotlin.coroutines.cancellation.CancellationException

/**
 * Ktor client 로 부르는 fake-pg. JSON 은 계약과 같은 [ContractJson]으로 읽고 쓴다 (ADR-0002).
 * 엔진을 받으므로 테스트는 MockEngine 을 넣는다.
 */
class KtorFakePgClient(
    private val engine: HttpClientEngine,
    settings: FakePgSettings,
) : FakePgClient,
    AutoCloseable {
    private val http =
        HttpClient(engine) {
            expectSuccess = false
            install(HttpTimeout) {
                connectTimeoutMillis = settings.connectTimeoutMs
                requestTimeoutMillis = settings.requestTimeoutMs
            }
            defaultRequest { url(settings.baseUrl.trimEnd('/') + "/") }
        }

    override suspend fun requestPayment(
        idempotencyKey: UUID,
        request: PaymentRequest,
    ): PaymentResponse {
        val response =
            try {
                http.post("v1/payments") {
                    header(IDEMPOTENCY_KEY, idempotencyKey.toString())
                    setBody(TextContent(ContractJson.write(request), ContentType.Application.Json))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: IOException) {
                // 타임아웃(HttpRequestTimeoutException)·연결 실패 모두 IOException 이다. 같은 키로 재시도한다.
                return PaymentResponse.Unavailable("${e::class.simpleName}: ${e.message}")
            }
        val body = response.bodyAsText()
        return when {
            response.status == HttpStatusCode.OK -> {
                val approved = ContractJson.mapper.readValue(body, ApprovedBody::class.java)
                PaymentResponse.Approved(TxnId(approved.txnId), approved.approvedAt)
            }

            response.status == HttpStatusCode.PaymentRequired -> {
                PaymentResponse.Declined(ContractJson.mapper.readValue(body, ErrorBody::class.java).code)
            }

            response.status.value >= SERVER_ERROR -> {
                PaymentResponse.Unavailable("HTTP ${response.status.value}")
            }

            else -> {
                PaymentResponse.Invalid(response.status.value, body)
            }
        }
    }

    override suspend fun getFaults(): FaultsStatus {
        val response = http.get("api/fakepg/faults")
        check(response.status == HttpStatusCode.OK) { "fake-pg 장애 주입 상태를 읽지 못했다: HTTP ${response.status.value}" }
        return ContractJson.mapper.readValue(response.bodyAsText(), FaultsStatus::class.java)
    }

    /** 엔진을 직접 넘겨 만든 client 는 엔진을 닫지 않으므로 둘 다 닫는다. */
    override fun close() {
        http.close()
        engine.close()
    }

    internal data class ApprovedBody(
        val txnId: String,
        val approvedAt: Instant,
    )

    internal data class ErrorBody(
        val code: String,
    )

    private companion object {
        const val IDEMPOTENCY_KEY = "Idempotency-Key"
        const val SERVER_ERROR = 500
    }
}
