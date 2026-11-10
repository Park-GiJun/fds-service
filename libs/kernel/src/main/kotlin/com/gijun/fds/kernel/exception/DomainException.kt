package com.gijun.fds.kernel.exception

interface ErrorCode {
    val code: String
}

sealed class DomainException(
    val errorCode: ErrorCode,
    override val message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

abstract class ValidationException(
    errorCode: ErrorCode,
    message: String,
    cause: Throwable? = null,
) : DomainException(errorCode, message, cause)

abstract class UnauthorizedException(
    errorCode: ErrorCode,
    message: String,
    cause: Throwable? = null,
) : DomainException(errorCode, message, cause)

abstract class ForbiddenException(
    errorCode: ErrorCode,
    message: String,
    cause: Throwable? = null,
) : DomainException(errorCode, message, cause)

abstract class NotFoundException(
    errorCode: ErrorCode,
    message: String,
    cause: Throwable? = null,
) : DomainException(errorCode, message, cause)

abstract class ConflictException(
    errorCode: ErrorCode,
    message: String,
    cause: Throwable? = null,
) : DomainException(errorCode, message, cause)

abstract class LockedException(
    errorCode: ErrorCode,
    message: String,
    cause: Throwable? = null,
) : DomainException(errorCode, message, cause)

abstract class UnavailableException(
    errorCode: ErrorCode,
    message: String,
    cause: Throwable? = null,
) : DomainException(errorCode, message, cause)

abstract class UnprocessableException(
    errorCode: ErrorCode,
    message: String,
    cause: Throwable? = null,
) : DomainException(errorCode, message, cause)
