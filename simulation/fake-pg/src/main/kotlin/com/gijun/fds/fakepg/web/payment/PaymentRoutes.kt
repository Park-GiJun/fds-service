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

private const val UUID_LENGTH = 36

fun Route.paymentRoutes(service: PaymentService) {
    post("/v1/payments") {
        val idempotencyKey =
            call.request.headers["Idempotency-Key"]
                ?: throw InvalidPaymentRequestException("Idempotency-Key 헤더가 필요하다")
        val key =
            idempotencyKey
                .takeIf { it.length == UUID_LENGTH }
                ?.let { runCatching { UUID.fromString(it) }.getOrNull() }
                ?: throw InvalidPaymentRequestException("Idempotency-Key 는 UUID 여야 한다: $idempotencyKey")
        val payment = call.receive<PaymentRequest>().toModel()
        call.respond(PaymentResponse.from(service.authorize(key, payment)))
    }
}
