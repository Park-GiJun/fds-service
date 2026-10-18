package com.gijun.fds.shared.web

import com.gijun.fds.kernel.exception.ConflictException
import com.gijun.fds.kernel.exception.DomainException
import com.gijun.fds.kernel.exception.ForbiddenException
import com.gijun.fds.kernel.exception.LockedException
import com.gijun.fds.kernel.exception.NotFoundException
import com.gijun.fds.kernel.exception.UnauthorizedException
import com.gijun.fds.kernel.exception.UnavailableException
import com.gijun.fds.kernel.exception.ValidationException
import io.github.oshai.kotlinlogging.KotlinLogging
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.ExceptionHandler
import org.springframework.web.bind.annotation.RestControllerAdvice

private val log = KotlinLogging.logger {}

/** 응답 봉투 (naming §7). 성공이면 `data`, 실패면 `error`만 채운다. */
data class ApiResponse<T>(
    val data: T? = null,
    val error: ApiError? = null,
) {
    companion object {
        fun <T> ok(data: T): ApiResponse<T> = ApiResponse(data = data)

        fun failure(
            code: String,
            message: String,
        ): ApiResponse<Nothing> = ApiResponse(error = ApiError(code, message))
    }
}

data class ApiError(
    val code: String,
    val message: String,
)

/** [DomainException] 카테고리 → HTTP status. 에러코드 enum 에는 status 를 넣지 않는다 (CLAUDE.md). */
@RestControllerAdvice
class GlobalExceptionHandler {
    @ExceptionHandler(DomainException::class)
    fun handleDomain(exception: DomainException): ResponseEntity<ApiResponse<Nothing>> {
        val status = statusOf(exception)
        if (status.is5xxServerError) log.warn(exception) { "서비스 사용 불가 code=${exception.errorCode.code}" }
        return ResponseEntity.status(status).body(ApiResponse.failure(exception.errorCode.code, exception.message))
    }

    @ExceptionHandler(Exception::class)
    fun handleUnexpected(exception: Exception): ResponseEntity<ApiResponse<Nothing>> {
        log.error(exception) { "처리하지 못한 예외" }
        return ResponseEntity
            .status(HttpStatus.INTERNAL_SERVER_ERROR)
            .body(ApiResponse.failure(INTERNAL_ERROR, "내부 오류가 발생했다"))
    }

    companion object {
        private const val INTERNAL_ERROR = "INTERNAL_ERROR"

        fun statusOf(exception: DomainException): HttpStatus =
            when (exception) {
                is ValidationException -> HttpStatus.BAD_REQUEST
                is UnauthorizedException -> HttpStatus.UNAUTHORIZED
                is ForbiddenException -> HttpStatus.FORBIDDEN
                is NotFoundException -> HttpStatus.NOT_FOUND
                is ConflictException -> HttpStatus.CONFLICT
                is LockedException -> HttpStatus.LOCKED
                is UnavailableException -> HttpStatus.SERVICE_UNAVAILABLE
            }
    }
}
