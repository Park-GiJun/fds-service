package com.gijun.fds.fakepg.support

/** `POST /v1/payments` 요청 테스트 데이터. 봇이 보내는 것과 같은 JSON 본문 (SIM001 §6.1). */
object PaymentRequests {
    const val IDEMPOTENCY_KEY = "0f8fad5b-d9cb-469f-a165-70867728950e"

    val validBody =
        """
        {
          "userId": "u_000001",
          "merchantId": "m_000010",
          "mcc": "5411",
          "amount": 35000,
          "currency": "KRW",
          "channel": "ONLINE",
          "country": "KR",
          "cardMasked": "1234-56**-****-7890"
        }
        """.trimIndent()

    // amount 가 빠진 본문
    val missingAmountBody =
        """
        {
          "userId": "u_000001",
          "merchantId": "m_000010",
          "mcc": "5411",
          "currency": "KRW",
          "channel": "ONLINE",
          "country": "KR",
          "cardMasked": "1234-56**-****-7890"
        }
        """.trimIndent()
}
