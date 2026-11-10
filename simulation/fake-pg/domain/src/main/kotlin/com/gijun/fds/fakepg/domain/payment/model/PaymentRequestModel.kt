package com.gijun.fds.fakepg.domain.payment.model

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.UserId
import java.time.Instant
import java.util.UUID

data class PaymentRequestModel(
    val idempotencyKey: UUID,
    val userId: UserId,
    val money: Money,
    val simulatedApprovedAt: Instant?,
) {
    init {
        require(money.amount > 0) { "amount must be positive: ${money.amount}" }
    }
}
