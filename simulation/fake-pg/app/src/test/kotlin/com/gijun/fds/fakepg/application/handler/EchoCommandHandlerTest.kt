package com.gijun.fds.fakepg.application.handler

import com.gijun.fds.fakepg.application.dto.command.EchoMessageCommand
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset

class EchoCommandHandlerTest :
    FunSpec({
        test("받은 메시지와 주입한 시계의 현재 시각을 돌려준다") {
            val now = Instant.parse("2026-11-07T03:12:45.140Z")
            val handler = EchoCommandHandler(Clock.fixed(now, ZoneOffset.UTC))

            val result = handler.echoMessage(EchoMessageCommand("안녕 @everyone"))

            result.message shouldBe "안녕 @everyone"
            result.receivedAt shouldBe now
        }
    })
