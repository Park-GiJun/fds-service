package com.gijun.fds.fakepg

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.fakepg.infrastructure.persistence.FakePgDatabase
import com.gijun.fds.fakepg.support.FakePgTestDatabase
import com.gijun.fds.fakepg.support.PaymentRequests
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.net.ServerSocket

// e2e: 진짜 기동 모듈 module() 을 진짜 PostgreSQL 에 붙여 띄우고 HTTP 로 부른다.
// Kafka 발행·원장 기록은 아직 구현 전이라 여기서 보지 않는다 (M0 §10).
class FakePgApplicationTest :
    FunSpec({
        // application.conf 대신 쓴다. 환경변수(FAKEPG_DB 등) 없이 테스트 DB 를 넘긴다.
        fun ApplicationTestBuilder.fakePg(settings: FakePgDatabase.Settings) {
            environment {
                config =
                    MapApplicationConfig(
                        "fake-pg.db.url" to settings.url,
                        "fake-pg.db.username" to settings.username,
                        "fake-pg.db.password" to settings.password,
                        "fake-pg.db.pool-size" to settings.poolSize.toString(),
                    )
            }
            application { module() }
        }

        test("DB 에 붙어 기동하고 결제 요청에 200 APPROVED 를 돌려준다") {
            testApplication {
                fakePg(FakePgTestDatabase.newSettings())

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

        test("기동 모듈의 StatusPages 가 잘못된 Idempotency-Key 를 400 오류 본문으로 바꾼다") {
            testApplication {
                fakePg(FakePgTestDatabase.newSettings())

                val response =
                    client.post("/v1/payments") {
                        header("Idempotency-Key", "1-2-3-4-5")
                        contentType(ContentType.Application.Json)
                        setBody(PaymentRequests.validBody)
                    }

                response.status shouldBe HttpStatusCode.BadRequest
                val body = ContractJson.mapper.readTree(response.bodyAsText())
                body["code"].asString() shouldBe "INVALID_PAYMENT_REQUEST"
                body["message"].asString().isNotBlank() shouldBe true
            }
        }

        test("DB 에 접속할 수 없으면 기동이 실패한다") {
            val closedPort = ServerSocket(0).use { it.localPort }
            val unreachable = FakePgTestDatabase.newSettings().copy(url = "r2dbc:postgresql://localhost:$closedPort/fds_fakepg")

            shouldThrowAny {
                testApplication {
                    fakePg(unreachable)
                    startApplication()
                }
            }
        }
    })
