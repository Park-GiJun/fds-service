package com.gijun.fds.shared.web

import com.gijun.fds.kernel.exception.ConflictException
import com.gijun.fds.kernel.exception.ErrorCode
import com.gijun.fds.kernel.exception.NotFoundException
import com.gijun.fds.kernel.exception.UnprocessableException
import com.gijun.fds.kernel.exception.ValidationException
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import org.springframework.http.HttpStatus

private enum class SampleErrorCode : ErrorCode {
    SAMPLE_INVALID,
    SAMPLE_NOT_FOUND,
    SAMPLE_DUPLICATED,
    SAMPLE_UNPROCESSABLE,
    ;

    override val code: String get() = name
}

private class SampleInvalidException : ValidationException(SampleErrorCode.SAMPLE_INVALID, "잘못된 요청")

private class SampleNotFoundException : NotFoundException(SampleErrorCode.SAMPLE_NOT_FOUND, "없다")

private class SampleDuplicatedException : ConflictException(SampleErrorCode.SAMPLE_DUPLICATED, "이미 있다")

private class SampleUnprocessableException : UnprocessableException(SampleErrorCode.SAMPLE_UNPROCESSABLE, "진행 불가능")

class GlobalExceptionHandlerTest :
    FunSpec({
        val handler = GlobalExceptionHandler()

        test("HTTP status 는 예외 카테고리가 정한다") {
            GlobalExceptionHandler.statusOf(SampleInvalidException()) shouldBe HttpStatus.BAD_REQUEST
            GlobalExceptionHandler.statusOf(SampleNotFoundException()) shouldBe HttpStatus.NOT_FOUND
            GlobalExceptionHandler.statusOf(SampleDuplicatedException()) shouldBe HttpStatus.CONFLICT
            GlobalExceptionHandler.statusOf(SampleUnprocessableException()) shouldBe HttpStatus.UNPROCESSABLE_CONTENT
        }

        test("응답 본문에는 에러코드와 한국어 메시지가 담긴다") {
            val response = handler.handleDomain(SampleNotFoundException())

            response.statusCode shouldBe HttpStatus.NOT_FOUND
            response.body?.error shouldBe ApiError("SAMPLE_NOT_FOUND", "없다")
        }

        test("처리할 수 없는 요청은 422 와 에러코드로 답한다") {
            val response = handler.handleDomain(SampleUnprocessableException())

            response.statusCode.value() shouldBe 422
            response.body?.error shouldBe ApiError("SAMPLE_UNPROCESSABLE", "진행 불가능")
        }

        test("예상하지 못한 예외는 내부 정보를 숨기고 500 으로 답한다") {
            val response = handler.handleUnexpected(IllegalStateException("비밀 내부 상태"))

            response.statusCode shouldBe HttpStatus.INTERNAL_SERVER_ERROR
            response.body?.error?.code shouldBe "INTERNAL_ERROR"
        }
    })
