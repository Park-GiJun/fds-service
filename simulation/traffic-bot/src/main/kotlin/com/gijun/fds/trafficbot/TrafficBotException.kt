package com.gijun.fds.trafficbot

import io.ktor.http.HttpStatusCode

/**
 * 제어 API 가 HTTP 상태로 바꿔 돌려주는 예외. FDS 바깥 시스템이라 libs/kernel 의 DomainException 을 쓰지 않는다 (ADR-0002).
 */
sealed class TrafficBotException(
    val status: HttpStatusCode,
    val code: String,
    override val message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

/** 실행 시작 요청이나 제어 요청 값이 잘못됐다. */
class InvalidRunRequestException(
    message: String,
    cause: Throwable? = null,
) : TrafficBotException(HttpStatusCode.BadRequest, "INVALID_RUN_REQUEST", message, cause)

/** 없는 `runId`. 실행 상태는 메모리에만 있어 봇이 재시작하면 사라진다 (SIM001 §5.1). */
class RunNotFoundException(
    runId: String,
) : TrafficBotException(HttpStatusCode.NotFound, "RUN_NOT_FOUND", "실행이 없다: runId=$runId")

/** 지금 상태에서 받을 수 없는 요청: 두 번째 실행 시작, 따라잡기 중 rate 변경·즉석 주입 (SIM001 §5.1). */
class RunConflictException(
    message: String,
) : TrafficBotException(HttpStatusCode.Conflict, "RUN_CONFLICT", message)

/** fake-pg 나 Kafka 에 닿지 못해 실행을 시작하지 못했다. */
class DependencyUnavailableException(
    message: String,
    cause: Throwable,
) : TrafficBotException(HttpStatusCode.ServiceUnavailable, "DEPENDENCY_UNAVAILABLE", message, cause)
