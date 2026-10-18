package com.gijun.fds.shared.application.port.outbound

/**
 * 트랜잭션 경계. **application 핸들러만** 연다 (ADR-0006). 어댑터는 열지 않는다.
 *
 * 블록 안에서 다시 `write`/`read`를 부르면 바깥 트랜잭션에 합류한다.
 * 실패하면 롤백하고 예외를 그대로 던진다. 재시도는 하지 않는다 (블록 안 도메인 로직이 두 번 실행되면 안 된다).
 */
interface TransactionPort {
    /** 명령. 쓰기 트랜잭션. */
    suspend fun <T> write(block: suspend () -> T): T

    /** 조회. 읽기 전용 트랜잭션. */
    suspend fun <T> read(block: suspend () -> T): T
}
