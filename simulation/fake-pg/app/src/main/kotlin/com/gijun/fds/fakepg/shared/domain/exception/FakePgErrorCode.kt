package com.gijun.fds.fakepg.shared.domain.exception

import com.gijun.fds.kernel.exception.ErrorCode

enum class FakePgErrorCode : ErrorCode {
    INVALID_PAYMENT_REQUEST,
    IDEMPOTENCY_KEY_MISMATCH,
    PG_UNAVAILABLE,
    ;

    override val code: String get() = name
}
