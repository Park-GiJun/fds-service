package com.gijun.fds.trafficbot.infrastructure.adapter.inbound.web.echo

import com.gijun.fds.trafficbot.application.handler.EchoCommandHandler
import io.kotest.core.spec.style.FunSpec
import org.springframework.http.MediaType
import org.springframework.test.web.reactive.server.WebTestClient

class EchoWebAdapterTest :
    FunSpec({
        val client = WebTestClient.bindToController(EchoWebAdapter(EchoCommandHandler())).build()

        test("POST /api/sim/echo 는 본문의 message 를 ApiResponse 로 감싸 돌려준다") {
            client
                .post()
                .uri("/api/sim/echo")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""{"message":"안녕 @everyone"}""")
                .exchange()
                .expectStatus()
                .isOk
                .expectBody()
                .jsonPath("$.data.message")
                .isEqualTo("안녕 @everyone")
                .jsonPath("$.error")
                .doesNotExist()
        }
    })
