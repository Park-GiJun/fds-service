package com.gijun.fds.fakepg.application.dto.result

import com.gijun.fds.contracts.vo.TxnId
import java.time.Instant

data class AuthorizePaymentResult(
    val txnId: TxnId,
    val approvedAt: Instant,
)
