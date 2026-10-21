package com.gijun.fds.fakepg.payment.web

import com.gijun.fds.fakepg.exception.InvalidPaymentRequestException
import com.gijun.fds.fakepg.payment.web.v1.PaymentRequest
import com.gijun.fds.fakepg.payment.web.v1.PaymentResponse
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import java.util.UUID

private val log = KotlinLogging.logger {}

// 8-4-4-4-12 형식의 UUID 문자열 길이
private const val UUID_LENGTH = 36

/** `POST /v1/payments` (SIM001 §6.1). 지금은 받은 요청을 로그로 남기고 승인만 돌려준다. */
fun Route.paymentRoutes() {
    post("/v1/payments") {
        val idempotencyKey =
            call.request.headers["Idempotency-Key"]
                ?: throw InvalidPaymentRequestException("Idempotency-Key 헤더가 필요하다")
        // UUID.fromString 은 "1-2-3-4-5" 같은 짧은 값도 받아 주므로 정식 길이(36자)를 먼저 확인한다.
        val key =
            idempotencyKey
                .takeIf { it.length == UUID_LENGTH }
                ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                ?: throw InvalidPaymentRequestException("Idempotency-Key 는 UUID 여야 한다: $idempotencyKey")
        val request = call.receive<PaymentRequest>()
        log.info { "결제 요청 받음 $request" }
        call.respond(PaymentResponse(status = "APPROVED"))
    }
}
