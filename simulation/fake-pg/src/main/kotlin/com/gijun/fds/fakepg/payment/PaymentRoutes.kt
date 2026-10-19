package com.gijun.fds.fakepg.payment

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.fakepg.FakePgException
import com.gijun.fds.fakepg.InvalidPaymentRequestException
import com.gijun.fds.fakepg.fault.FaultInjector
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

/** `POST /v1/payments` (SIM001 §6.1). 실제 PG 를 흉내 내므로 FDS 의 `/api/<svc>` 경로 규칙을 따르지 않는다. */
fun Route.paymentRoutes(
    authorization: PaymentAuthorization,
    faults: FaultInjector,
) {
    post("/v1/payments") {
        val key =
            call.request.headers[IDEMPOTENCY_KEY]
                ?: throw InvalidPaymentRequestException("$IDEMPOTENCY_KEY 헤더가 필요하다")
        val body =
            try {
                call.receive<PaymentBody>()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                throw InvalidPaymentRequestException("결제 요청 본문을 읽지 못했다: ${e.message}")
            }
        val request = body.toRequest(key)

        // 응답 지연은 처리(원장 기록 · 발행)를 마친 뒤 응답 직전에 넣는다 (SIM001 §6.2). 거절 · 503 도 같다.
        val approved =
            try {
                authorization.authorize(request)
            } catch (e: FakePgException) {
                delay(faults.responseDelayMs())
                throw e
            }
        delay(faults.responseDelayMs())
        call.respond(PaymentResponse.from(approved))
    }
}

private const val IDEMPOTENCY_KEY = "Idempotency-Key"

/** 결제 요청 본문. 금액은 원 단위 정수 (overview §6). */
data class PaymentBody(
    val userId: String,
    val merchantId: String,
    val mcc: String,
    val amount: Long,
    val currency: String,
    val channel: String,
    val country: String,
    val cardMasked: String,
    val simulatedApprovedAt: Instant? = null,
) {
    fun toRequest(idempotencyKey: String): PaymentRequest {
        val key =
            runCatching { UUID.fromString(idempotencyKey) }
                .getOrElse { throw InvalidPaymentRequestException("$IDEMPOTENCY_KEY 는 UUID 여야 한다: $idempotencyKey") }
        if (amount <= 0) throw InvalidPaymentRequestException("금액은 0 보다 커야 한다: $amount")
        listOf(
            "userId" to userId,
            "merchantId" to merchantId,
            "mcc" to mcc,
            "channel" to channel,
            "country" to country,
            "cardMasked" to cardMasked,
        ).firstOrNull { (_, value) -> value.isBlank() }
            ?.let { (name, _) -> throw InvalidPaymentRequestException("$name 이 비어 있다") }
        val money =
            runCatching { Money(amount, currency) }
                .getOrElse { throw InvalidPaymentRequestException(it.message ?: "금액이 잘못됐다") }

        return PaymentRequest(
            idempotencyKey = key,
            userId = UserId(userId),
            merchantId = merchantId,
            mcc = mcc,
            money = money,
            channel = channel,
            country = country,
            cardMasked = cardMasked,
            simulatedApprovedAt = simulatedApprovedAt,
        )
    }
}

data class PaymentResponse(
    val txnId: String,
    val status: String,
    val approvedAt: Instant,
) {
    companion object {
        fun from(approved: ApprovedPayment): PaymentResponse =
            PaymentResponse(
                txnId = approved.txnId.value,
                status = APPROVED,
                approvedAt = approved.approvedAt,
            )

        private const val APPROVED = "APPROVED"
    }
}
