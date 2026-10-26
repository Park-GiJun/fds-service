package com.gijun.fds.trafficbot.infrastructure.client.fakepg

import com.gijun.fds.trafficbot.infrastructure.client.fakepg.v1.PaymentRequest
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.plugins.ServerResponseException
import io.ktor.client.request.HttpRequestData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import java.time.Instant
import java.util.UUID

class FakePgClientTest :
    FunSpec({
        val settings = FakePgClient.Settings(baseUrl = "http://fake-pg:19320/", requestTimeoutMs = 30_000)
        val key = UUID.fromString("0192f3a4-5b6c-7d8e-9f01-23456789abcd")
        val approvedAt = Instant.parse("2026-07-28T01:02:03.123456Z")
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
        val approvedBody = """{"status":"APPROVED","txnId":"pg_01JB0000000000000000000000","approvedAt":"$approvedAt"}"""

        fun jsonEngine(
            status: HttpStatusCode,
            body: String,
            captured: MutableList<Pair<HttpRequestData, String>> = mutableListOf(),
        ) = MockEngine { req ->
            captured += req to String(req.body.toByteArray())
            respond(body, status, headersOf(HttpHeaders.ContentType, "application/json"))
        }

        test("승인 응답의 txnId 와 approvedAt 을 읽는다") {
            FakePgClient(jsonEngine(HttpStatusCode.OK, approvedBody), settings).use {
                val response = it.authorize(key, request)

                response.status shouldBe "APPROVED"
                response.txnId shouldBe "pg_01JB0000000000000000000000"
                response.approvedAt shouldBe approvedAt
            }
        }

        test("POST /v1/payments 에 Idempotency-Key 헤더와 JSON 본문을 보낸다") {
            val captured = mutableListOf<Pair<HttpRequestData, String>>()
            FakePgClient(jsonEngine(HttpStatusCode.OK, approvedBody, captured), settings).use {
                it.authorize(key, request.copy(simulatedApprovedAt = approvedAt))
            }

            val (sent, body) = captured.single()
            sent.method shouldBe HttpMethod.Post
            sent.url.toString() shouldBe "http://fake-pg:19320/v1/payments"
            sent.headers["Idempotency-Key"] shouldBe key.toString()
            body shouldContain "\"userId\":\"u_000001\""
            body shouldContain "\"simulatedApprovedAt\":\"$approvedAt\""
        }

        test("REALTIME 요청처럼 simulatedApprovedAt 이 없으면 값을 싣지 않거나 null 로 보낸다") {
            val captured = mutableListOf<Pair<HttpRequestData, String>>()
            FakePgClient(jsonEngine(HttpStatusCode.OK, approvedBody, captured), settings).use {
                it.authorize(key, request)
            }

            captured.single().second shouldNotContain "\"simulatedApprovedAt\":\""
        }

        test("503 이면 예외를 던진다") {
            val body = """{"code":"PG_UNAVAILABLE","message":"x"}"""
            FakePgClient(jsonEngine(HttpStatusCode.ServiceUnavailable, body), settings).use {
                shouldThrow<ServerResponseException> { it.authorize(key, request) }
                    .response.status shouldBe HttpStatusCode.ServiceUnavailable
            }
        }

        test("스킴 없는 주소는 설정에서 거부한다") {
            shouldThrow<IllegalArgumentException> {
                FakePgClient.Settings(baseUrl = "fake-pg:19320", requestTimeoutMs = 30_000)
            }
        }
    })
