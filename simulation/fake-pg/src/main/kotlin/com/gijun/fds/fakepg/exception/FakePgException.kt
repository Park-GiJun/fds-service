package com.gijun.fds.fakepg.exception

import io.ktor.http.HttpStatusCode

sealed class FakePgException(
    val status: HttpStatusCode,
    val code: String,
    override val message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

class InvalidPaymentRequestException(
    message: String,
    cause: Throwable? = null,
) : FakePgException(HttpStatusCode.BadRequest, "INVALID_PAYMENT_REQUEST", message, cause)

class IdempotencyKeyMismatchException(
    message: String,
) : FakePgException(HttpStatusCode.UnprocessableEntity, "IDEMPOTENCY_KEY_MISMATCH", message)

class PaymentDeclinedException(
    message: String,
) : FakePgException(HttpStatusCode.PaymentRequired, "PAYMENT_DECLINED", message)

class PgUnavailableException(
    message: String,
    cause: Throwable? = null,
) : FakePgException(HttpStatusCode.ServiceUnavailable, "PG_UNAVAILABLE", message, cause)

data class ErrorResponse(
    val code: String,
    val message: String,
)
