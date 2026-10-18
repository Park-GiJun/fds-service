package com.gijun.fds.contracts.vo

/** 결제한 사용자. FDS 는 불투명 문자열로 다루고 접두어를 파싱하지 않는다 (naming §10). JSON 에는 문자열 그대로 나간다. */
@JvmInline
value class UserId(
    val value: String,
) {
    init {
        require(value.isNotBlank()) { "userId 는 비어 있을 수 없다" }
    }

    override fun toString(): String = value
}
