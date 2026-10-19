package com.gijun.fds.trafficbot.payment

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.trafficbot.TrafficBotFixtures
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldNotContain
import io.kotest.matchers.types.shouldBeInstanceOf
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.headersOf
import java.io.IOException
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.delay

class KtorFakePgClientTest :
    FunSpec({
        val approvedAt = Instant.parse("2026-08-01T10:00:00Z")
        val request =
            PaymentRequest(
                userId = "u_000001",
                merchantId = "m_0001",
                mcc = "5814",
                amount = 8_000,
                currency = "KRW",
                channel = "OFFLINE",
                country = "KR",
                cardMasked = "****-****-****-1234",
                simulatedApprovedAt = approvedAt,
            )
        val json = headersOf(HttpHeaders.ContentType, "application/json")

        fun client(
            requestTimeoutMs: Long = 5_000,
            handler: suspend MockRequestHandleScope.(HttpRequestData) -> HttpResponseData,
        ): KtorFakePgClient =
            KtorFakePgClient(MockEngine(handler), TrafficBotFixtures.settings().fakePg.copy(requestTimeoutMs = requestTimeoutMs))

        test("200 이면 txnId 와 approvedAt 을 돌려주고, 요청에 Idempotency-Key 와 계약 본문을 싣는다") {
            val key = UUID.randomUUID()
            var seen: HttpRequestData? = null
            val client =
                client {
                    seen = it
                    respond("""{"txnId":"pg_01J","status":"APPROVED","approvedAt":"$approvedAt"}""", HttpStatusCode.OK, json)
                }

            client.requestPayment(key, request) shouldBe PaymentResponse.Approved(TxnId("pg_01J"), approvedAt)

            val sent = requireNotNull(seen)
            sent.url.toString() shouldBe "http://fake-pg/v1/payments"
            sent.headers["Idempotency-Key"] shouldBe key.toString()
            val body = ContractJson.mapper.readTree((sent.body as TextContent).text)
            body.get("amount").asLong() shouldBe 8_000
            body.get("simulatedApprovedAt").asString() shouldBe approvedAt.toString()
        }

        test("REALTIME 요청은 simulatedApprovedAt 필드를 아예 보내지 않는다") {
            var body = ""
            val client =
                client {
                    body = (it.body as TextContent).text
                    respond("""{"txnId":"pg_01J","status":"APPROVED","approvedAt":"$approvedAt"}""", HttpStatusCode.OK, json)
                }
            client.requestPayment(UUID.randomUUID(), request.copy(simulatedApprovedAt = null))
            body shouldNotContain "simulatedApprovedAt"
        }

        test("402 는 거절, 400 은 잘못된 요청, 503 은 재시도 대상으로 나눈다") {
            client { respond("""{"code":"PAYMENT_DECLINED","message":"거절"}""", HttpStatusCode.PaymentRequired, json) }
                .requestPayment(UUID.randomUUID(), request) shouldBe PaymentResponse.Declined("PAYMENT_DECLINED")
            client { respond("""{"code":"INVALID_PAYMENT_REQUEST"}""", HttpStatusCode.BadRequest, json) }
                .requestPayment(UUID.randomUUID(), request)
                .shouldBeInstanceOf<PaymentResponse.Invalid>()
                .status shouldBe 400
            client { respond("""{"code":"EVENT_PUBLISH_FAILED"}""", HttpStatusCode.ServiceUnavailable, json) }
                .requestPayment(UUID.randomUUID(), request)
                .shouldBeInstanceOf<PaymentResponse.Unavailable>()
        }

        test("타임아웃과 연결 실패는 재시도 대상이다") {
            client(requestTimeoutMs = 200) {
                delay(5_000)
                respond("{}", HttpStatusCode.OK, json)
            }.requestPayment(UUID.randomUUID(), request).shouldBeInstanceOf<PaymentResponse.Unavailable>()
            client { throw IOException("connection refused") }
                .requestPayment(UUID.randomUUID(), request)
                .shouldBeInstanceOf<PaymentResponse.Unavailable>()
        }

        test("장애 주입 상태에서 anyEnabled 를 읽는다") {
            val client =
                client {
                    it.url.encodedPath shouldBe "/api/fakepg/faults"
                    respond(
                        """{"latency":{"distribution":"NONE","meanMs":0},"declineRate":0.1,"anyEnabled":true}""",
                        HttpStatusCode.OK,
                        json,
                    )
                }
            client.getFaults() shouldBe FaultsStatus(anyEnabled = true)
        }
    })
