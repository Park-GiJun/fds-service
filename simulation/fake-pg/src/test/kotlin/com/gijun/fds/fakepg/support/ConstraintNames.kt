package com.gijun.fds.fakepg.support

import io.r2dbc.postgresql.api.PostgresqlException

/**
 * 예외 원인 사슬에서 PostgreSQL 제약 이름을 찾는다. 제약 위반이 아니면 `null`.
 *
 * fake-pg 는 shared 의 `ConstraintViolations`를 쓸 수 없다 (ADR-0002). 같은 방식의 판별 함수가 main 에 생기면 이것을 지우고 그것을 쓴다.
 */
fun constraintNameOf(throwable: Throwable): String? =
    generateSequence(throwable) { it.cause.takeIf { cause -> cause !== it } }
        .filterIsInstance<PostgresqlException>()
        .firstNotNullOfOrNull { it.errorDetails.constraintName.orElse(null) }
