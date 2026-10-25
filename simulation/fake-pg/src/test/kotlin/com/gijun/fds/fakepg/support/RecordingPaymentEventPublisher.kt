package com.gijun.fds.fakepg.support

import com.gijun.fds.contracts.message.TransactionAuthorizedV1
import com.gijun.fds.fakepg.infrastructure.kafka.PaymentEventPublisher
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicInteger

class RecordingPaymentEventPublisher : PaymentEventPublisher {
    val published: MutableList<TransactionAuthorizedV1> = CopyOnWriteArrayList()
    private val failuresLeft = AtomicInteger()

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
