package com.gijun.fds.kernel.exception

/**
 * 서비스 에러 코드. 서비스마다 enum 하나(`DetectionErrorCode`, `AlertErrorCode`)가 구현한다.
 * enum 에 HTTP status 를 넣지 않는다 — status 는 예외 카테고리가 정한다 (CLAUDE.md).
 */
interface ErrorCode {
    /** `<SUBJECT>_<PROBLEM>` (naming §11). enum 이면 `name`을 그대로 쓴다. */
    val code: String
}

/**
 * 모든 서비스 예외의 뿌리. 서비스 예외는 아래 카테고리 중 하나를 상속하고, `RuntimeException`을 직접 상속하지 않는다.
 * 카테고리가 HTTP status 를 정한다 (libs/shared 의 `GlobalExceptionHandler`).
 *
 * 메시지는 한국어로 쓰고 식별자를 넣되 시크릿·PII 는 넣지 않는다 (code-convention §6).
 */
sealed class DomainException(
    val errorCode: ErrorCode,
    override val message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

/** 400 */
abstract class ValidationException(
    errorCode: ErrorCode,
    message: String,
    cause: Throwable? = null,
) : DomainException(errorCode, message, cause)

/** 401 */
abstract class UnauthorizedException(
    errorCode: ErrorCode,
    message: String,
    cause: Throwable? = null,
) : DomainException(errorCode, message, cause)

/** 403 */
abstract class ForbiddenException(
    errorCode: ErrorCode,
    message: String,
    cause: Throwable? = null,
) : DomainException(errorCode, message, cause)

/** 404 */
abstract class NotFoundException(
    errorCode: ErrorCode,
    message: String,
    cause: Throwable? = null,
) : DomainException(errorCode, message, cause)

/** 409 */
abstract class ConflictException(
    errorCode: ErrorCode,
    message: String,
    cause: Throwable? = null,
) : DomainException(errorCode, message, cause)

/** 423 */
abstract class LockedException(
    errorCode: ErrorCode,
    message: String,
    cause: Throwable? = null,
) : DomainException(errorCode, message, cause)

/** 503 */
abstract class UnavailableException(
    errorCode: ErrorCode,
    message: String,
    cause: Throwable? = null,
) : DomainException(errorCode, message, cause)
