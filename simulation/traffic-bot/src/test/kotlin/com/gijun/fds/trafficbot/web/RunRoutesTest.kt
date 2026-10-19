package com.gijun.fds.trafficbot.web

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.trafficbot.InMemoryFakePgClient
import com.gijun.fds.trafficbot.RecordingEventPublisher
import com.gijun.fds.trafficbot.TrafficBotFixtures
import com.gijun.fds.trafficbot.run.RunRegistry
import com.gijun.fds.trafficbot.trafficBotModule
import io.kotest.assertions.nondeterministic.eventually
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.patch
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.time.Clock
import java.time.ZoneOffset
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import tools.jackson.databind.JsonNode

class RunRoutesTest :
    FunSpec({
        val noScenarios = """{"SPIKE_10X":0,"DRIFT":0,"COLD_LARGE":0,"LEGIT_BIG_PURCHASE":0}"""

        /** 따라잡기가 오래 걸리게(1 TPS) 시작한다. 409 를 확인하려면 CATCH_UP 에 머물러야 한다. */
        val slowCatchUp = """{"seed":1,"userCount":50,"catchUpDays":10,"catchUpTps":1,"scenarioQuantities":$noScenarios}"""

        fun withBot(block: suspend ApplicationTestBuilder.(InMemoryFakePgClient) -> Unit) {
            val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
            val client = InMemoryFakePgClient()
            try {
                testApplication {
                    application {
                        trafficBotModule(
                            RunRegistry(
                                settings = TrafficBotFixtures.settings(),
                                fakePg = client,
                                publisher = RecordingEventPublisher(),
                                wallClock = Clock.fixed(TrafficBotFixtures.T0, ZoneOffset.UTC),
                                scope = scope,
                            ),
                        )
                    }
                    block(client)
                }
            } finally {
                scope.cancel()
            }
        }

        suspend fun HttpClient.postJson(
            path: String,
            json: String,
        ): HttpResponse =
            post(path) {
                contentType(ContentType.Application.Json)
                setBody(json)
            }

        suspend fun HttpResponse.json(): JsonNode = ContractJson.mapper.readTree(bodyAsText())

        test("실행을 시작하면 runId 를 돌려주고, 조회하면 상태·구간·카운터·명세가 보인다") {
            withBot {
                val started = client.postJson("/api/sim/runs", slowCatchUp)
                started.status shouldBe HttpStatusCode.Created
                val runId = started.json().get("runId").asString()

                val run = client.get("/api/sim/runs/$runId").json()
                run.get("status").asString() shouldBe "RUNNING"
                run.get("phase").asString() shouldBe "CATCH_UP"
                run.get("spec").get("seed").asLong() shouldBe 1
                run.get("spec").get("userCount").asInt() shouldBe 50
                run.get("counters").has("approvedByScenario") shouldBe true

                client
                    .post("/api/sim/runs/$runId/stop")
                    .json()
                    .get("status")
                    .asString() shouldBe "STOPPED"
            }
        }

        test("진행 중인 실행이 있으면 두 번째 시작은 409 다") {
            withBot {
                val runId =
                    client
                        .postJson("/api/sim/runs", slowCatchUp)
                        .json()
                        .get("runId")
                        .asString()

                client.postJson("/api/sim/runs", slowCatchUp).status shouldBe HttpStatusCode.Conflict

                client.post("/api/sim/runs/$runId/stop")
                client.postJson("/api/sim/runs", slowCatchUp).status shouldBe HttpStatusCode.Created
            }
        }

        test("따라잡기 중에는 rate 변경과 즉석 주입이 409 다") {
            withBot {
                val runId =
                    client
                        .postJson("/api/sim/runs", slowCatchUp)
                        .json()
                        .get("runId")
                        .asString()

                client
                    .patch("/api/sim/runs/$runId/rate") {
                        contentType(ContentType.Application.Json)
                        setBody("""{"tps":10}""")
                    }.status shouldBe HttpStatusCode.Conflict
                client
                    .postJson("/api/sim/runs/$runId/injections", """{"scenario":"SPIKE_10X","count":1}""")
                    .status shouldBe HttpStatusCode.Conflict

                client.post("/api/sim/runs/$runId/stop")
            }
        }

        test("없는 runId 는 404 다") {
            withBot {
                val unknown = "0199f000-0000-7000-8000-00000000dead"
                client.get("/api/sim/runs/$unknown").status shouldBe HttpStatusCode.NotFound
                client.post("/api/sim/runs/$unknown/stop").status shouldBe HttpStatusCode.NotFound
                client
                    .patch("/api/sim/runs/$unknown/rate") {
                        contentType(ContentType.Application.Json)
                        setBody("""{"tps":10}""")
                    }.status shouldBe HttpStatusCode.NotFound
            }
        }

        test("잘못된 시작 요청은 400 이다") {
            withBot {
                client
                    .postJson("/api/sim/runs", """{"personaMix":{"STUDENT":90,"OFFICE_WORKER":40,"HIGH_SPENDER":0,"SUBSCRIBER":0}}""")
                    .status shouldBe HttpStatusCode.BadRequest
                client.postJson("/api/sim/runs", """{"userCount":"many"}""").status shouldBe HttpStatusCode.BadRequest
                client
                    .postJson("/api/sim/runs", """{"userCount":20,"catchUpDays":10,"scenarioQuantities":{"COLD_LARGE":5}}""")
                    .status shouldBe HttpStatusCode.BadRequest
            }
        }

        test("실시간 구간에서는 rate 를 바꾸고 SPIKE 를 즉석 주입할 수 있다. 다른 시나리오는 400 이다") {
            withBot { fakePg ->
                val body = """{"seed":3,"userCount":50,"catchUpDays":30,"realtimeTps":0,"scenarioQuantities":$noScenarios}"""
                val runId =
                    client
                        .postJson("/api/sim/runs", body)
                        .json()
                        .get("runId")
                        .asString()
                eventually(20.seconds) {
                    client
                        .get("/api/sim/runs/$runId")
                        .json()
                        .get("phase")
                        .asString() shouldBe "REALTIME"
                }
                val sentBefore =
                    client
                        .get("/api/sim/runs/$runId")
                        .json()
                        .get("counters")
                        .get("sent")
                        .asLong()

                client
                    .patch("/api/sim/runs/$runId/rate") {
                        contentType(ContentType.Application.Json)
                        setBody("""{"tps":0}""")
                    }.status shouldBe HttpStatusCode.OK
                client
                    .postJson("/api/sim/runs/$runId/injections", """{"scenario":"DRIFT","count":1}""")
                    .status shouldBe HttpStatusCode.BadRequest
                client
                    .postJson("/api/sim/runs/$runId/injections", """{"scenario":"LEGIT_BIG_PURCHASE","count":2}""")
                    .status shouldBe HttpStatusCode.Accepted

                eventually(10.seconds) {
                    val counters = client.get("/api/sim/runs/$runId").json().get("counters")
                    counters.get("sent").asLong() shouldBe sentBefore + 2
                    counters.get("approvedByScenario").get("LEGIT_BIG_PURCHASE").asLong() shouldBe 2
                }
                // 실시간 결제는 simulatedApprovedAt 을 보내지 않는다
                fakePg.received.takeLast(2).all { it.request.simulatedApprovedAt == null } shouldBe true

                client
                    .post("/api/sim/runs/$runId/stop")
                    .json()
                    .get("status")
                    .asString() shouldBe "STOPPED"
            }
        }
    })
