package com.gijun.fds.shared.infrastructure.kafka

open class NonRetryableRecordException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

class ContractViolationException(
    message: String,
    cause: Throwable? = null,
) : NonRetryableRecordException(message, cause)

class InfrastructureUnavailableException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
