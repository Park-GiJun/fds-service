package com.gijun.fds.trafficbot

import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respondOk
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.testApplication

class TrafficBotApplicationTest :
    FunSpec({
        test("설정이 있으면 기동한다") {
            testApplication {
                environment {
                    config =
                        MapApplicationConfig(
                            "sim.fake-pg.base-url" to "http://fake-pg:19320",
                            "sim.fake-pg.request-timeout-ms" to "1000",
                        )
                }
                application { trafficBot(fakePgEngine = MockEngine { respondOk() }) }

                client.get("/").status shouldBe HttpStatusCode.NotFound
            }
        }

        test("fake-pg 주소가 없으면 기동이 실패한다") {
            shouldThrowAny {
                testApplication {
                    environment { config = MapApplicationConfig("sim.fake-pg.request-timeout-ms" to "1000") }
                    application { trafficBot(fakePgEngine = MockEngine { respondOk() }) }
                    startApplication()
                }
            }
        }
    })
