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
) : RuntimeException(message)

/** 요청이 계약에 맞지 않는다. 재시도해도 결과가 같다. */
class InvalidPaymentRequestException(
    message: String,
) : FakePgException(HttpStatusCode.BadRequest, "INVALID_PAYMENT_REQUEST", message)

/** 오류 응답 본문. */
data class ErrorResponse(
    val code: String,
    val message: String,
)
