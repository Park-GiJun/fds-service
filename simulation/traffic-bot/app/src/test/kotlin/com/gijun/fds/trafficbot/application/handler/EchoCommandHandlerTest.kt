package com.gijun.fds.trafficbot.application.handler

import com.gijun.fds.trafficbot.application.dto.command.EchoMessageCommand
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class EchoCommandHandlerTest :
    FunSpec({
        test("입력한 메시지를 그대로 돌려준다") {
            val result = EchoCommandHandler().echoMessage(EchoMessageCommand("안녕 @everyone"))

            result.message shouldBe "안녕 @everyone"
        }
    })
