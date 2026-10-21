package com.gijun.fds.trafficbot.infrastructure.client.fakepg.v1

/** fake-pg 결제 요청 본문 (SIM001 §6.1). 봇과 fake-pg 는 서로 다른 시스템이라 각자 정의한다. */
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

/** fake-pg 결제 응답. */
data class PaymentResponse(
    val status: String,
)
