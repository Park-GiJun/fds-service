package com.gijun.fds.contracts.vo

/** 승인된 결제 1건. fake-pg 가 `pg_<ULID>`로 만들지만 FDS 는 불투명 문자열로 다룬다 (naming §10). */
@JvmInline
value class TxnId(
    val value: String,
) {
    init {
        require(value.isNotBlank()) { "txnId 는 비어 있을 수 없다" }
    }

    override fun toString(): String = value
}
