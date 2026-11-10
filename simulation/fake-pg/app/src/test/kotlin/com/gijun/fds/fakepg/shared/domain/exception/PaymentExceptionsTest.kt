package com.gijun.fds.fakepg.shared.domain.exception

import com.gijun.fds.shared.web.ApiError
import com.gijun.fds.shared.web.GlobalExceptionHandler
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldContain
import io.kotest.matchers.string.shouldNotContain
import java.util.UUID

class PaymentExceptionsTest :
    FunSpec({
        val handler = GlobalExceptionHandler()
        val idempotencyKey = UUID.fromString("0f8c2b1e-3a4d-4e5f-8a9b-1c2d3e4f5a6b")

        test("결제 요청 형식 오류는 400 INVALID_PAYMENT_REQUEST 로 답하고 사유를 메시지에 남긴다") {
            val response = handler.handleDomain(InvalidPaymentRequestException("simulatedApprovedAt 이 미래다"))

            response.statusCode.value() shouldBe 400
            response.body?.error?.code shouldBe "INVALID_PAYMENT_REQUEST"
            response.body?.error?.message shouldBe "결제 요청이 올바르지 않습니다: simulatedApprovedAt 이 미래다"
        }

        test("같은 키에 다른 본문이면 422 IDEMPOTENCY_KEY_MISMATCH 로 답하고 키를 메시지에 남긴다") {
            val response = handler.handleDomain(IdempotencyKeyMismatchException(idempotencyKey))

            response.statusCode.value() shouldBe 422
            response.body?.error?.code shouldBe "IDEMPOTENCY_KEY_MISMATCH"
            response.body?.error?.message shouldContain idempotencyKey.toString()
        }

        test("발행 실패는 503 PG_UNAVAILABLE 로 답한다") {
            val response = handler.handleDomain(PgUnavailableException("승인 이벤트 발행 실패"))

            response.statusCode.value() shouldBe 503
            response.body?.error shouldBe ApiError("PG_UNAVAILABLE", "결제 승인을 처리할 수 없습니다: 승인 이벤트 발행 실패")
        }

        test("원인 예외는 cause 로 이어지고 응답 메시지에는 드러나지 않는다") {
            val cause = IllegalArgumentException("amount 는 0보다 커야 한다")
            val exception = InvalidPaymentRequestException("amount 오류", cause)

            exception.cause shouldBe cause
            handler
                .handleDomain(exception)
                .body
                ?.error
                ?.message shouldNotContain "0보다 커야"
        }

        test("에러코드의 code 는 enum 이름과 같다") {
            FakePgErrorCode.entries.forEach { it.code shouldBe it.name }
        }
    })
