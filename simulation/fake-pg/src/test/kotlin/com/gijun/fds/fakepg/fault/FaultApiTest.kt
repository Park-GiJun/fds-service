package com.gijun.fds.fakepg.fault

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.fakepg.FakePgTestApp.autoAckProducer
import com.gijun.fds.fakepg.FakePgTestApp.withFakePg
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.put
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import kotlin.random.Random
import tools.jackson.databind.JsonNode
import tools.jackson.databind.node.ObjectNode

class FaultApiTest :
    FunSpec({
        val path = "/api/fakepg/faults"

        fun settingsJson(
            distribution: String = "EXPONENTIAL",
            meanMs: Long = 120,
            declineRate: Double = 0.1,
            duplicateRate: Double = 0.2,
            reorderRate: Double = 0.05,
            reorderDelayMs: Long = 2_000,
        ): String =
            """
            {"latency":{"distribution":"$distribution","meanMs":$meanMs},"declineRate":$declineRate,
             "duplicateRate":$duplicateRate,"reorder":{"rate":$reorderRate,"delayMs":$reorderDelayMs}}
            """.trimIndent()

        suspend fun HttpClient.putFaults(json: String): HttpResponse =
            put(path) {
                contentType(ContentType.Application.Json)
                setBody(json)
            }

        suspend fun HttpResponse.json(): JsonNode = ContractJson.mapper.readTree(bodyAsText())

        test("기본 상태는 전부 꺼짐이고 anyEnabled 가 false 다") {
            withFakePg(autoAckProducer()) {
                val response = client.get(path)

                response.status shouldBe HttpStatusCode.OK
                response.json() shouldBe
                    ContractJson.mapper.readTree(
                        """
                        {"latency":{"distribution":"NONE","meanMs":0},"declineRate":0.0,"duplicateRate":0.0,
                         "reorder":{"rate":0.0,"delayMs":0},"anyEnabled":false}
                        """.trimIndent(),
                    )
            }
        }

        test("PUT 으로 바꾼 설정을 돌려주고 GET 에도 남는다") {
            val faults = FaultInjector(Random(1))
            withFakePg(autoAckProducer(), faults) {
                val put = client.putFaults(settingsJson())

                put.status shouldBe HttpStatusCode.OK
                val expected = ContractJson.mapper.readTree(settingsJson())
                (expected as ObjectNode).put("anyEnabled", true)
                put.json() shouldBe expected
                client.get(path).json() shouldBe expected
                faults.settings().latency shouldBe LatencyFault(LatencyDistribution.EXPONENTIAL, meanMs = 120)
            }
        }

        test("전부 0 으로 되돌리면 anyEnabled 가 false 다") {
            withFakePg(autoAckProducer()) {
                client.putFaults(settingsJson())

                val response = client.putFaults(settingsJson("FIXED", 0, 0.0, 0.0, 0.0, 0))

                response.json().get("anyEnabled").asBoolean() shouldBe false
            }
        }

        test("비율이 [0, 1] 밖이거나 ms 가 음수거나 분포 이름이 틀리면 400 이고 설정은 그대로다") {
            val faults = FaultInjector(Random(1))
            withFakePg(autoAckProducer(), faults) {
                listOf(
                    settingsJson(declineRate = 1.5),
                    settingsJson(duplicateRate = -0.1),
                    settingsJson(reorderRate = 2.0),
                    settingsJson(meanMs = -1),
                    settingsJson(reorderDelayMs = -5),
                    settingsJson(distribution = "GAUSSIAN"),
                    """{"declineRate":0.5}""",
                ).forEach { json ->
                    val response = client.putFaults(json)

                    response.status shouldBe HttpStatusCode.BadRequest
                    response.json().get("code").asString() shouldBe "INVALID_FAULT_SETTINGS"
                }
                faults.settings() shouldBe FaultSettings.OFF
            }
        }
    })
