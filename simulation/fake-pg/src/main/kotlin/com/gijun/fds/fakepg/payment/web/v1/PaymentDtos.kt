package com.gijun.fds.fakepg.payment.web.v1

/** 결제 요청 본문 (SIM001 §6.1). 금액은 원 단위 정수다. */
data class PaymentRequest(
    val userId: String,
    val merchantId: String,
    val mcc: String,
    val amount: Long,
    val currency: String,
    val channel: String,
    val country: String,
    val cardMasked: String,
)

/** 결제 응답. `txnId` · `approvedAt`은 승인 처리를 만들 때 추가한다. */
data class PaymentResponse(
    val status: String,
)
