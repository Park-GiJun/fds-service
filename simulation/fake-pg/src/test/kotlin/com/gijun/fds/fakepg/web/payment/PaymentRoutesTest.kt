package com.gijun.fds.fakepg.web.payment

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.fakepg.exception.ErrorResponse
import com.gijun.fds.fakepg.exception.FakePgException
import com.gijun.fds.fakepg.support.PaymentRequests
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withTests
import io.kotest.matchers.shouldBe
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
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

// web 계층만 본다: DB 없이 라우트의 요청 검증과 오류 응답 형식을 확인한다. 기동 모듈 전체는 FakePgApplicationTest 가 본다.
class PaymentRoutesTest :
    FunSpec({
        // FakePgApplication.module() 의 HTTP 설정과 같게 둔다. module() 은 DB 에 붙으므로 여기서 부를 수 없다.
        fun ApplicationTestBuilder.routesOnly() {
            application {
                install(StatusPages) {
                    exception<FakePgException> { call, cause ->
                        call.respond(cause.status, ErrorResponse(cause.code, cause.message))
                    }
                }
                install(ContentNegotiation) {
                    register(ContentType.Application.Json, JacksonConverter(ContractJson.mapper))
                }
                routing { paymentRoutes() }
            }
        }

        test("정식 UUID Idempotency-Key 와 계약에 맞는 본문이면 200 APPROVED") {
            testApplication {
                routesOnly()

                val response =
                    client.post("/v1/payments") {
                        header("Idempotency-Key", PaymentRequests.IDEMPOTENCY_KEY)
                        contentType(ContentType.Application.Json)
                        setBody(PaymentRequests.validBody)
                    }

                response.status shouldBe HttpStatusCode.OK
                ContractJson.mapper.readTree(response.bodyAsText())["status"].asString() shouldBe "APPROVED"
            }
        }

        test("Idempotency-Key 가 없으면 400 INVALID_PAYMENT_REQUEST") {
            testApplication {
                routesOnly()

                val response =
                    client.post("/v1/payments") {
                        contentType(ContentType.Application.Json)
                        setBody(PaymentRequests.validBody)
                    }

                response.status shouldBe HttpStatusCode.BadRequest
                ContractJson.mapper.readTree(response.bodyAsText())["code"].asString() shouldBe "INVALID_PAYMENT_REQUEST"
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
                    routesOnly()

                    val response =
                        client.post("/v1/payments") {
                            header("Idempotency-Key", key)
                            contentType(ContentType.Application.Json)
                            setBody(PaymentRequests.validBody)
                        }

                    response.status shouldBe HttpStatusCode.BadRequest
                    ContractJson.mapper.readTree(response.bodyAsText())["code"].asString() shouldBe "INVALID_PAYMENT_REQUEST"
                }
            }
        }

        test("본문에 필수 필드가 빠지면 400") {
            testApplication {
                routesOnly()

                val response =
                    client.post("/v1/payments") {
                        header("Idempotency-Key", PaymentRequests.IDEMPOTENCY_KEY)
                        contentType(ContentType.Application.Json)
                        setBody(PaymentRequests.missingAmountBody)
                    }

                response.status shouldBe HttpStatusCode.BadRequest
            }
        }
    })
