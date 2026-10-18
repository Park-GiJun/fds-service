package com.gijun.fds.fakepg.payment

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import java.time.Instant
import java.util.UUID

/** `payment` 표 한 행 (SIM001 §6.1). */
data class PaymentRecord(
    val idempotencyKey: UUID,
    val txnId: TxnId,
    val userId: UserId,
    val money: Money,
    val approvedAt: Instant?,
    val status: PaymentStatus,
)

enum class PaymentStatus {
    /** 승인했고 이벤트 발행 ack 를 기다리는 중. 재시도하면 이 txnId 로 다시 발행한다. */
    PENDING,

    /** 이벤트 발행 ack 를 받았다. 재요청에는 저장된 txnId 를 그대로 돌려준다. */
    PUBLISHED,

    /** 거절. 이벤트가 없다. 장애 주입(M1)에서만 생긴다. */
    DECLINED,
}
