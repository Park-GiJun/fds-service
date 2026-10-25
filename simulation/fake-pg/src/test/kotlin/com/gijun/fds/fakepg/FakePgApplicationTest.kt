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
import org.apache.kafka.clients.producer.MockProducer
import org.apache.kafka.clients.producer.Producer
import org.apache.kafka.common.serialization.StringSerializer

// e2e: 진짜 기동 모듈 fakePg() 를 진짜 PostgreSQL 에 붙여 띄우고 HTTP 로 부른다. Kafka 는 MockProducer 로 바꿔 끼운다.
// 흐름의 세부(재시도 · 동시 요청)는 PaymentServiceTest 가 본다. 여기서는 조립이 맞는지(요청 → 원장 → 발행 → 응답)만 본다.
class FakePgApplicationTest :
    FunSpec({
        // application.conf 대신 쓴다. 환경변수(FAKEPG_DB 등) 없이 테스트 DB 를 넘긴다.
        fun ApplicationTestBuilder.fakePg(
            settings: FakePgDatabase.Settings,
            connectProducer: () -> Producer<String, String> = { MockProducer(true, null, StringSerializer(), StringSerializer()) },
        ) {
            environment {
                config =
                    MapApplicationConfig(
                        "fake-pg.db.url" to settings.url,
                        "fake-pg.db.username" to settings.username,
                        "fake-pg.db.password" to settings.password,
                        "fake-pg.db.pool-size" to settings.poolSize.toString(),
                    )
            }
            application { fakePg(connectProducer) }
        }

        test("결제 요청이면 payment.transaction.authorized.v1 을 발행하고 그 txnId 로 200 APPROVED 를 돌려준다") {
            val producer = MockProducer(true, null, StringSerializer(), StringSerializer())
            testApplication {
                fakePg(FakePgTestDatabase.newSettings()) { producer }

                val response =
                    client.post("/v1/payments") {
                        header("Idempotency-Key", PaymentRequests.IDEMPOTENCY_KEY)
                        contentType(ContentType.Application.Json)
                        setBody(PaymentRequests.validBody)
                    }

                response.status shouldBe HttpStatusCode.OK
                val body = ContractJson.mapper.readTree(response.bodyAsText())
                body["status"].asString() shouldBe "APPROVED"
                val record = producer.history().single()
                record.topic() shouldBe "payment.transaction.authorized.v1"
                record.key() shouldBe "u_000001"
                ContractJson.mapper.readTree(record.value())["payload"]["txnId"].asString() shouldBe body["txnId"].asString()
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

        test("Kafka 에 연결할 수 없으면 기동이 실패한다") {
            shouldThrowAny {
                testApplication {
                    fakePg(FakePgTestDatabase.newSettings()) { error("브로커 없음") }
                    startApplication()
                }
            }
        }
    })
