package com.gijun.fds.fakepg.payment

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import java.time.Instant
import java.util.UUID

/** 검증을 마친 결제 요청. HTTP 본문 → 이 값으로 바꾸는 일은 [PaymentRoutes]가 한다. */
data class PaymentRequest(
    val idempotencyKey: UUID,
    val userId: UserId,
    val merchantId: String,
    val mcc: String,
    val money: Money,
    val channel: String,
    val country: String,
    val cardMasked: String,
    val simulatedApprovedAt: Instant?,
) {
    fun toPendingRecord(
        txnId: TxnId,
        approvedAt: Instant,
    ): PaymentRecord =
        PaymentRecord(
            idempotencyKey = idempotencyKey,
            txnId = txnId,
            userId = userId,
            money = money,
            approvedAt = approvedAt,
            status = PaymentStatus.PENDING,
        )
}
