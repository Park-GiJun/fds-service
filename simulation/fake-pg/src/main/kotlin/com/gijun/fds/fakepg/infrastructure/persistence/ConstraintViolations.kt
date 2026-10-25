package com.gijun.fds.fakepg.infrastructure.persistence

import io.r2dbc.postgresql.api.PostgresqlException

object ConstraintViolations {
    fun nameOf(throwable: Throwable): String? =
        generateSequence(throwable) { it.cause.takeIf { cause -> cause !== it } }
            .filterIsInstance<PostgresqlException>()
            .firstNotNullOfOrNull { it.errorDetails.constraintName.orElse(null) }
}
