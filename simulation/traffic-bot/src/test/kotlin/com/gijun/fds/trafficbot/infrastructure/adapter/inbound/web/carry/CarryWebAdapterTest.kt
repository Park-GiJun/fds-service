package com.gijun.fds.trafficbot.infrastructure.adapter.inbound.web.carry

import com.gijun.fds.shared.web.GlobalExceptionHandler
import com.gijun.fds.trafficbot.application.dto.command.CarryMessageCommand
import com.gijun.fds.trafficbot.application.dto.result.CarryMessageResult
import com.gijun.fds.trafficbot.application.port.inbound.CarryMessageUseCase
import com.gijun.fds.trafficbot.shared.domain.exception.FakePgUnavailableException
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.micrometer.tracing.Tracer
import java.time.Instant
import org.springframework.http.MediaType
import org.springframework.test.web.reactive.server.WebTestClient

class CarryWebAdapterTest :
    FunSpec({
        val botAt = Instant.parse("2026-11-07T03:12:45.123Z")
        val fakePgAt = Instant.parse("2026-11-07T03:12:45.140Z")
        val fakePgTraceId = "4bf92f3577b34da6a3ce929d0e0e4736"

        fun client(useCase: CarryMessageUseCase): WebTestClient =
            WebTestClient
                .bindToController(CarryWebAdapter(useCase, Tracer.NOOP))
                .controllerAdvice(GlobalExceptionHandler())
                .build()

        test("POST /api/sim/carry 는 두 앱이 받은 시각과 fake-pg traceId 를 ApiResponse 로 돌려준다") {
            val received = mutableListOf<CarryMessageCommand>()
            val useCase =
                object : CarryMessageUseCase {
                    override suspend fun carryMessage(command: CarryMessageCommand): CarryMessageResult {
                        received += command
                        return CarryMessageResult(command.message, botAt, fakePgAt, fakePgTraceId)
                    }
                }

            client(useCase)
                .post()
                .uri("/api/sim/carry")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""{"message":"안녕"}""")
                .exchange()
                .expectStatus()
                .isOk
                .expectBody()
                .jsonPath("$.data.message")
                .isEqualTo("안녕")
                .jsonPath("$.data.trafficBotReceivedAt")
                .isEqualTo("2026-11-07T03:12:45.123Z")
                .jsonPath("$.data.fakePgReceivedAt")
                .isEqualTo("2026-11-07T03:12:45.140Z")
                .jsonPath("$.data.fakePgTraceId")
                .isEqualTo(fakePgTraceId)
                .jsonPath("$.error")
                .doesNotExist()

            received shouldBe listOf(CarryMessageCommand("안녕"))
        }

        test("fake-pg 에 닿지 못하면 503 FAKE_PG_UNAVAILABLE 이다") {
            val useCase =
                object : CarryMessageUseCase {
                    override suspend fun carryMessage(command: CarryMessageCommand): CarryMessageResult =
                        throw FakePgUnavailableException("WebClientRequestException")
                }

            client(useCase)
                .post()
                .uri("/api/sim/carry")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""{"message":"안녕"}""")
                .exchange()
                .expectStatus()
                .isEqualTo(503)
                .expectBody()
                .jsonPath("$.error.code")
                .isEqualTo("FAKE_PG_UNAVAILABLE")
                .jsonPath("$.data")
                .doesNotExist()
        }
    })
