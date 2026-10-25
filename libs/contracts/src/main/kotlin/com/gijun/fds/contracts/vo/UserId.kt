package com.gijun.fds.contracts.vo

@JvmInline
value class UserId(
    val value: String,
) {
    init {
        require(value.isNotBlank()) { "userId 는 비어 있을 수 없다" }
    }

    override fun toString(): String = value
}
