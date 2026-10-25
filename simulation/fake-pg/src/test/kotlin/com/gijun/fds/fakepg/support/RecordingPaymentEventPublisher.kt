package com.gijun.fds.fakepg.support

import com.gijun.fds.contracts.message.TransactionAuthorizedV1
import com.gijun.fds.fakepg.infrastructure.kafka.PaymentEventPublisher
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

/**
 * 발행한 페이로드를 쌓아 두는 테스트 대역. [failNext]만큼은 ack 대신 예외를 던진다 (발행 실패 흉내, SIM001 §8.2).
 */
class RecordingPaymentEventPublisher : PaymentEventPublisher {
    val published: MutableList<TransactionAuthorizedV1> = CopyOnWriteArrayList()
    private val failuresLeft = AtomicInteger()

    /** 다음 [count]번의 발행을 실패시킨다. */
    fun failNext(count: Int = 1) {
        failuresLeft.set(count)
    }

    override suspend fun publishTransactionAuthorized(payload: TransactionAuthorizedV1) {
        if (failuresLeft.getAndUpdate { if (it > 0) it - 1 else 0 } > 0) {
            throw IllegalStateException("발행 ack 를 받지 못했다 (테스트)")
        }
        published += payload
    }
}
