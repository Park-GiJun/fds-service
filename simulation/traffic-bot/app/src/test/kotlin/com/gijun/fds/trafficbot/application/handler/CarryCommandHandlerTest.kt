package com.gijun.fds.trafficbot.application.handler

import com.gijun.fds.trafficbot.application.dto.command.CarryMessageCommand
import com.gijun.fds.trafficbot.application.port.outbound.client.EchoQueryClientPort
import com.gijun.fds.trafficbot.application.port.outbound.client.FakePgEchoReply
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class CarryCommandHandlerTest :
    FunSpec({
        test("봇이 받은 시각과 fake-pg 가 돌려준 시각 · traceId 를 함께 돌려준다") {
            val botNow = Instant.parse("2026-11-07T03:12:45.123Z")
            val fakePgAt = Instant.parse("2026-11-07T03:12:45.140Z")
            val sent = mutableListOf<String>()
            val port =
                object : EchoQueryClientPort {
                    override suspend fun echoAtFakePg(message: String): FakePgEchoReply {
                        sent += message
                        return FakePgEchoReply(message, fakePgAt, "4bf92f3577b34da6a3ce929d0e0e4736")
                    }
                }

            val result = CarryCommandHandler(port, Clock.fixed(botNow, ZoneOffset.UTC)).carryMessage(CarryMessageCommand("안녕"))

            sent shouldBe listOf("안녕")
            result.message shouldBe "안녕"
            result.trafficBotReceivedAt shouldBe botNow
            result.fakePgReceivedAt shouldBe fakePgAt
            result.fakePgTraceId shouldBe "4bf92f3577b34da6a3ce929d0e0e4736"
        }
    })
