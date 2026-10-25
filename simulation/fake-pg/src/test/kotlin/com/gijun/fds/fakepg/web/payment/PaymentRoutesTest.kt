package com.gijun.fds.fakepg.web.payment

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.fakepg.domain.payment.TxnIdGenerator
import com.gijun.fds.fakepg.exception.ErrorResponse
import com.gijun.fds.fakepg.exception.FakePgException
import com.gijun.fds.fakepg.infrastructure.persistence.FakePgDatabase
import com.gijun.fds.fakepg.infrastructure.persistence.payment.PaymentLedgerRepository
import com.gijun.fds.fakepg.service.payment.PaymentService
import com.gijun.fds.fakepg.support.FakePgTestDatabase
import com.gijun.fds.fakepg.support.PaymentRequests
import com.gijun.fds.fakepg.support.RecordingPaymentEventPublisher
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withTests
import io.kotest.matchers.shouldBe
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.serialization.jackson3.JacksonConverter
import io.ktor.server.application.install
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.routing.routing
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.time.Clock
import kotlin.random.Random
import tools.jackson.databind.JsonNode

// web 계층을 본다: 요청 검증, 서비스 결과를 HTTP 상태·본문으로 바꾸는 것. Kafka 는 발행 대역이다.
// 흐름 자체(재시도 · 동시 요청)는 PaymentServiceTest, 기동 모듈 전체는 FakePgApplicationTest 가 본다.
class PaymentRoutesTest :
    FunSpec({
        lateinit var db: FakePgDatabase
        lateinit var publisher: RecordingPaymentEventPublisher

        beforeEach {
            db = FakePgTestDatabase.connect()
            publisher = RecordingPaymentEventPublisher()
        }
        afterEach { db.close() }

        // FakePgApplication.fakePg() 의 HTTP 설정과 같게 둔다.
        fun ApplicationTestBuilder.routes() {
            val clock = Clock.systemUTC()
            val service = PaymentService(db, PaymentLedgerRepository(), publisher, TxnIdGenerator(clock, Random(1)), clock)
            application {
                install(StatusPages) {
                    exception<FakePgException> { call, cause ->
                        call.respond(cause.status, ErrorResponse(cause.code, cause.message))
                    }
                }
                install(ContentNegotiation) {
                    register(ContentType.Application.Json, JacksonConverter(ContractJson.mapper))
                }
                routing { paymentRoutes(service) }
            }
        }

        suspend fun ApplicationTestBuilder.pay(
            body: String = PaymentRequests.validBody,
            key: String? = PaymentRequests.IDEMPOTENCY_KEY,
        ): HttpResponse =
            client.post("/v1/payments") {
                key?.let { header("Idempotency-Key", it) }
                contentType(ContentType.Application.Json)
                setBody(body)
            }

        suspend fun HttpResponse.json(): JsonNode = ContractJson.mapper.readTree(bodyAsText())

        test("정식 UUID Idempotency-Key 와 계약에 맞는 본문이면 200 APPROVED 와 txnId · approvedAt") {
            testApplication {
                routes()

                val response = pay()

                response.status shouldBe HttpStatusCode.OK
                val body = response.json()
                body["status"].asString() shouldBe "APPROVED"
                body["txnId"].asString() shouldBe
                    publisher.published
                        .single()
                        .txnId.value
                body["approvedAt"].asString() shouldBe
                    publisher.published
                        .single()
                        .approvedAt
                        .toString()
            }
        }

        test("같은 Idempotency-Key 로 다시 보내면 같은 응답 본문이 온다") {
            testApplication {
                routes()

                val first = pay().bodyAsText()
                val second = pay().bodyAsText()

                second shouldBe first
            }
        }

        test("Idempotency-Key 가 없으면 400 INVALID_PAYMENT_REQUEST") {
            testApplication {
                routes()

                val response = pay(key = null)

                response.status shouldBe HttpStatusCode.BadRequest
                response.json()["code"].asString() shouldBe "INVALID_PAYMENT_REQUEST"
            }
        }

        context("Idempotency-Key 가 정식 36자 UUID 가 아니면 400 INVALID_PAYMENT_REQUEST") {
            withTests(
                nameFn = { "Idempotency-Key = '$it'" },
                // UUID.fromString 이 받아 주는 짧은 값, 길이는 맞지만 UUID 가 아닌 값, 빈 값
                "1-2-3-4-5",
                "0f8fad5b-d9cb-469f-a165-70867728950z",
                "",
            ) { key ->
                testApplication {
                    routes()

                    val response = pay(key = key)

                    response.status shouldBe HttpStatusCode.BadRequest
                    response.json()["code"].asString() shouldBe "INVALID_PAYMENT_REQUEST"
                }
            }
        }

        test("본문에 필수 필드가 빠지면 400") {
            testApplication {
                routes()

                pay(PaymentRequests.missingAmountBody).status shouldBe HttpStatusCode.BadRequest
            }
        }

        context("값 객체 검증에 걸리는 본문은 500 이 아니라 400 INVALID_PAYMENT_REQUEST") {
            withTests(
                nameFn = { it.first },
                "금액 0" to PaymentRequests.body(amount = 0),
                "음수 금액" to PaymentRequests.body(amount = -1),
                "소문자 통화" to PaymentRequests.body(currency = "krw"),
                "빈 userId" to PaymentRequests.body(userId = " "),
            ) { (_, body) ->
                testApplication {
                    routes()

                    val response = pay(body)

                    response.status shouldBe HttpStatusCode.BadRequest
                    response.json()["code"].asString() shouldBe "INVALID_PAYMENT_REQUEST"
                }
            }
        }

        test("simulatedApprovedAt 이 미래면 400 INVALID_PAYMENT_REQUEST") {
            testApplication {
                routes()

                val response = pay(PaymentRequests.body(simulatedApprovedAt = "2999-01-01T00:00:00Z"))

                response.status shouldBe HttpStatusCode.BadRequest
                response.json()["code"].asString() shouldBe "INVALID_PAYMENT_REQUEST"
            }
        }

        test("같은 Idempotency-Key 에 다른 금액이 오면 422 IDEMPOTENCY_KEY_MISMATCH") {
            testApplication {
                routes()
                pay()

                val response = pay(PaymentRequests.body(amount = 99_000))

                response.status shouldBe HttpStatusCode.UnprocessableEntity
                response.json()["code"].asString() shouldBe "IDEMPOTENCY_KEY_MISMATCH"
            }
        }

        test("발행 ack 를 받지 못하면 503 PG_UNAVAILABLE") {
            testApplication {
                routes()
                publisher.failNext()

                val response = pay()

                response.status shouldBe HttpStatusCode.ServiceUnavailable
                response.json()["code"].asString() shouldBe "PG_UNAVAILABLE"
            }
        }
    })
