package com.gijun.fds.fakepg

import io.ktor.http.HttpStatusCode

/**
 * fake-pg 가 HTTP 상태로 바꿔 돌려주는 예외. FDS 바깥 시스템이라 libs/kernel 의 DomainException 을 쓰지 않는다 (ADR-0002).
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
) : FakePgException(HttpStatusCode.BadRequest, "INVALID_PAYMENT_REQUEST", message)

/** 거절 판정이 원장에 있다. 같은 Idempotency-Key 의 재시도도 같은 거절을 받는다 (SIM001 §6.2). */
class PaymentDeclinedException(
    idempotencyKey: String,
) : FakePgException(HttpStatusCode.PaymentRequired, "PAYMENT_DECLINED", "결제가 거절됐다 idempotencyKey=$idempotencyKey")

/** 승인 이벤트 발행 ack 를 받지 못했다. 같은 Idempotency-Key 로 재시도하면 같은 txnId 로 다시 발행한다 (SIM001 §6.1). */
class EventPublishFailedException(
    cause: Throwable,
) : FakePgException(
        HttpStatusCode.ServiceUnavailable,
        "EVENT_PUBLISH_FAILED",
        "승인 이벤트 발행에 실패했다. 같은 Idempotency-Key 로 재시도한다",
        cause,
    )

/** 장애 주입 설정이 범위를 벗어났다 (SIM001 §6.3). */
class InvalidFaultSettingsException(
    message: String,
) : FakePgException(HttpStatusCode.BadRequest, "INVALID_FAULT_SETTINGS", message)
