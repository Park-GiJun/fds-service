package com.gijun.fds.shared.infrastructure.kafka

/**
 * 재시도해도 결과가 같은 레코드 오류. 백오프 없이 바로 `{topic}.DLT`로 보낸다 (CLAUDE.md Kafka 규칙).
 * 예: 역직렬화 실패, 계약 위반(금액 ≤ 0).
 */
open class NonRetryableRecordException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)

/** 이벤트가 계약(ADR-0007)에 맞지 않는다. 메시지에 어느 필드가 왜 틀렸는지 적는다. */
class ContractViolationException(
    message: String,
    cause: Throwable? = null,
) : NonRetryableRecordException(message, cause)

/**
 * Redis · DB · 브로커 같은 **인프라 장애**. DLT 로 보내지 않고 끝없이 재시도한다 — 그동안 그 파티션은 멈춘다.
 * 지연은 허용하지만 누락은 허용하지 않는다 (CLAUDE.md 불변식 5). 어댑터가 인프라 예외를 이것으로 감싸서 던진다.
 */
class InfrastructureUnavailableException(
    message: String,
    cause: Throwable? = null,
) : RuntimeException(message, cause)
