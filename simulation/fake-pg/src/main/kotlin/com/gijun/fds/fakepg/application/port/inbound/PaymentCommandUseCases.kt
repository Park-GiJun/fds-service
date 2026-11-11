package com.gijun.fds.fakepg.application.port.inbound

import com.gijun.fds.fakepg.application.dto.command.AuthorizePaymentCommand
import com.gijun.fds.fakepg.application.dto.result.AuthorizePaymentResult

interface AuthorizePaymentUseCase {
    suspend fun authorizePayment(command: AuthorizePaymentCommand): AuthorizePaymentResult
}
