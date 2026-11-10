package com.gijun.fds.fakepg.shared.domain.exception

import com.gijun.fds.kernel.exception.UnavailableException
import com.gijun.fds.kernel.exception.UnprocessableException
import com.gijun.fds.kernel.exception.ValidationException
import java.util.UUID

class InvalidPaymentRequestException(
    reason: String,
    cause: Throwable? = null,
) : ValidationException(
        errorCode = FakePgErrorCode.INVALID_PAYMENT_REQUEST,
        message = "결제 요청이 올바르지 않습니다: $reason",
        cause = cause,
    )

class IdempotencyKeyMismatchException(
    idempotencyKey: UUID,
) : UnprocessableException(
        errorCode = FakePgErrorCode.IDEMPOTENCY_KEY_MISMATCH,
        message = "같은 Idempotency-Key 에 userId · 금액 · 통화가 다른 요청입니다: idempotencyKey=$idempotencyKey",
    )

class PgUnavailableException(
    reason: String,
    cause: Throwable? = null,
) : UnavailableException(
        errorCode = FakePgErrorCode.PG_UNAVAILABLE,
        message = "결제 승인을 처리할 수 없습니다: $reason",
        cause = cause,
    )
