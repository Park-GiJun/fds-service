package com.gijun.fds.trafficbot

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.trafficbot.infrastructure.client.fakepg.v1.PaymentRequest
import com.gijun.fds.trafficbot.infrastructure.client.fakepg.v1.PaymentResponse
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.contentType
import io.ktor.serialization.jackson3.JacksonConverter
import java.util.UUID
import kotlinx.coroutines.runBlocking

private val log = KotlinLogging.logger {}

/** 지금은 fake-pg 에 결제 요청을 한 번 보내고 끝난다. 제어 API 와 가상 시계는 SIM001 §2 · §5. */
fun main() =
    runBlocking {
        val client =
            HttpClient(CIO) {
                install(ContentNegotiation) {
                    // fake-pg 와 같은 직렬화 규칙 (ADR-0007, ContractJson)
                    register(ContentType.Application.Json, JacksonConverter(ContractJson.mapper))
                }
            }
        client.use {
            val request =
                PaymentRequest(
                    userId = "u_000001",
                    merchantId = "m_0042",
                    mcc = "5812",
                    amount = 12_000,
                    currency = "KRW",
                    channel = "ONLINE",
                    country = "KR",
                    cardMasked = "****-****-****-1234",
                )
            val response: PaymentResponse =
                it
                    .post("http://localhost:19320/v1/payments") {
                        header("Idempotency-Key", UUID.randomUUID().toString())
                        contentType(ContentType.Application.Json)
                        setBody(request)
                    }.body()
            log.info { "fake-pg 응답 $response" }
        }
    }
