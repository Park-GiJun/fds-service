package com.gijun.fds.fakepg.exception

import io.ktor.http.HttpStatusCode

/**
 * fake-pg 가 HTTP 상태로 바꿔 돌려주는 예외. FDS 바깥 시스템이라 libs/kernel 의 DomainException 을 쓰지 않는다 (ADR-0002).
 *
 * @property status 이 예외를 돌려줄 HTTP 상태
 * @property code 응답 본문의 에러 코드
 */
sealed class FakePgException(
    val status: HttpStatusCode,
    val code: String,
    override val message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

/** 요청이 계약에 맞지 않는다. 재시도해도 결과가 같다. */
class InvalidPaymentRequestException(
    message: String,
    cause: Throwable? = null,
) : FakePgException(HttpStatusCode.BadRequest, "INVALID_PAYMENT_REQUEST", message, cause)

/** 같은 `Idempotency-Key`가 다른 결제(`userId`·금액·통화)로 다시 왔다. 재시도해도 결과가 같다 (SIM001 §6.1). */
class IdempotencyKeyMismatchException(
    message: String,
) : FakePgException(HttpStatusCode.UnprocessableEntity, "IDEMPOTENCY_KEY_MISMATCH", message)

/** 거절된 결제. 지금은 거절 규칙이 없어 원장에 `DECLINED`가 있을 때만 난다 (SIM001 §6.2). */
class PaymentDeclinedException(
    message: String,
) : FakePgException(HttpStatusCode.PaymentRequired, "PAYMENT_DECLINED", message)

/** PG 일시 장애. 발행 ack 실패와 서버 장애(0.1%)가 같은 코드다. 같은 `Idempotency-Key`로 재시도하면 된다 (SIM001 §6.1). */
class PgUnavailableException(
    message: String,
    cause: Throwable? = null,
) : FakePgException(HttpStatusCode.ServiceUnavailable, "PG_UNAVAILABLE", message, cause)

/** 오류 응답 본문. */
data class ErrorResponse(
    val code: String,
    val message: String,
)
