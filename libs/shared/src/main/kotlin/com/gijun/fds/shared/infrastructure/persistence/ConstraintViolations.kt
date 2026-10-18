package com.gijun.fds.shared.infrastructure.persistence

import io.r2dbc.postgresql.api.PostgresqlException

/**
 * 제약 위반을 **제약 이름**으로 판별한다. 에러 메시지를 파싱하지 않는다 (CLAUDE.md).
 *
 * ```
 * catch (e: Exception) {
 *     if (ConstraintViolations.nameOf(e) == "uq_alert_alert_id") return  // 이미 처리된 알림
 *     throw e
 * }
 * ```
 */
object ConstraintViolations {
    /** 예외 원인 사슬에서 PostgreSQL 제약 이름을 찾는다. 제약 위반이 아니면 `null`. */
    fun nameOf(throwable: Throwable): String? =
        generateSequence(throwable) { it.cause.takeIf { cause -> cause !== it } }
            .filterIsInstance<PostgresqlException>()
            .firstNotNullOfOrNull { it.errorDetails.constraintName.orElse(null) }
}
