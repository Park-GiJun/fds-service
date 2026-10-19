package com.gijun.fds.trafficbot.payment

import com.fasterxml.jackson.annotation.JsonInclude
import java.time.Instant

/**
 * fake-pg `POST /v1/payments` 본문 (SIM001 §6.1). 금액은 원 단위 정수.
 *
 * @property simulatedApprovedAt `CATCH_UP`에서만 보낸다 (§2.4). `REALTIME`이면 필드 자체를 빼고 fake-pg 시계를 쓰게 한다
 */
data class PaymentRequest(
    val userId: String,
    val merchantId: String,
    val mcc: String,
    val amount: Long,
    val currency: String,
    val channel: String,
    val country: String,
    val cardMasked: String,
    @field:JsonInclude(JsonInclude.Include.NON_NULL)
    val simulatedApprovedAt: Instant? = null,
)
