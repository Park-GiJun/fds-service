package com.gijun.fds.fakepg.application.dto.command

import com.gijun.fds.fakepg.domain.payment.model.PaymentRequestModel
import java.util.UUID

data class AuthorizePaymentCommand(
    val idempotencyKey: UUID,
    val request: PaymentRequestModel,
)
