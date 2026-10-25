package com.gijun.fds.fakepg.web.payment

import com.gijun.fds.fakepg.exception.InvalidPaymentRequestException
import com.gijun.fds.fakepg.service.payment.PaymentService
import com.gijun.fds.fakepg.web.payment.v1.PaymentRequest
import com.gijun.fds.fakepg.web.payment.v1.PaymentResponse
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import java.util.UUID

// 8-4-4-4-12 형식의 UUID 문자열 길이
private const val UUID_LENGTH = 36

/** `POST /v1/payments` (SIM001 §6.1). HTTP 를 벗겨 서비스에 넘기기만 한다. 판단은 [PaymentService]가 한다. */
fun Route.paymentRoutes(service: PaymentService) {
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
        val payment = call.receive<PaymentRequest>().toModel()
        call.respond(PaymentResponse.from(service.authorize(key, payment)))
    }
}
