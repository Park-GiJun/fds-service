package com.gijun.fds.trafficbot.infrastructure.client.fakepg.v1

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

data class PaymentResponse(
    val status: String,
)
