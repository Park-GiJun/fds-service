package com.gijun.fds.fakepg.ledger

import io.r2dbc.postgresql.api.PostgresqlException

/**
 * 제약 위반을 **제약 이름**으로 판별한다. 에러 메시지를 파싱하지 않는다 (CLAUDE.md).
 * libs/shared 의 같은 이름 객체와 동작이 같지만, fake-pg 는 shared 에 의존하지 않으므로 여기 따로 둔다 (ADR-0002).
 */
object ConstraintViolations {
    /** 예외 원인 사슬에서 PostgreSQL 제약 이름을 찾는다. 제약 위반이 아니면 `null`. */
    fun nameOf(throwable: Throwable): String? =
        generateSequence(throwable) { it.cause.takeIf { cause -> cause !== it } }
            .filterIsInstance<PostgresqlException>()
            .firstNotNullOfOrNull { it.errorDetails.constraintName.orElse(null) }
}
