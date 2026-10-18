package com.gijun.fds.contracts

import tools.jackson.databind.DeserializationFeature
import tools.jackson.databind.json.JsonMapper
import tools.jackson.module.kotlin.KotlinModule
import tools.jackson.module.kotlin.jacksonTypeRef

/**
 * 계약 JSON 의 직렬화 규칙 (ADR-0007). FDS 서비스와 시뮬레이션 앱이 **모두 이 매퍼로** 읽고 쓴다.
 * 규칙이 두 곳으로 나뉘면 같은 이벤트를 서로 다르게 해석하게 되고, 그 순간 계약이 깨진다.
 *
 * - `Instant`는 ISO-8601 문자열 (Jackson 3 기본값)
 * - 모르는 필드는 무시한다. 필드 추가만 허용하는 호환 규칙(ADR-0007)이 여기에 기댄다
 * - 숫자 필드에 `null`이 오면 실패한다 (0 으로 바꿔 읽지 않는다)
 * - enum 은 이름 그대로
 */
object ContractJson {
    val mapper: JsonMapper =
        JsonMapper
            .builder()
            .addModule(KotlinModule.Builder().build())
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .enable(DeserializationFeature.FAIL_ON_NULL_FOR_PRIMITIVES)
            .build()

    fun write(value: Any): String = mapper.writeValueAsString(value)

    inline fun <reified T> readEnvelope(json: String): EventEnvelope<T> = mapper.readValue(json, jacksonTypeRef<EventEnvelope<T>>())
}
