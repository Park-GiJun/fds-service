package com.gijun.fds.contracts.vo

@JvmInline
value class TxnId(
    val value: String,
) {
    init {
        require(value.isNotBlank()) { "txnId 는 비어 있을 수 없다" }
    }

    override fun toString(): String = value
}
