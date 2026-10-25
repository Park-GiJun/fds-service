package com.gijun.fds.fakepg.support

object PaymentRequests {
    const val IDEMPOTENCY_KEY = "0f8fad5b-d9cb-469f-a165-70867728950e"

    val validBody = body()

    fun body(
        userId: String = "u_000001",
        amount: Long = 35_000,
        currency: String = "KRW",
        simulatedApprovedAt: String? = null,
    ): String {
        val simulated = simulatedApprovedAt?.let { ", \"simulatedApprovedAt\": \"$it\"" } ?: ""
        return """
            {
              "userId": "$userId",
              "merchantId": "m_000010",
              "mcc": "5411",
              "amount": $amount,
              "currency": "$currency",
              "channel": "ONLINE",
              "country": "KR",
              "cardMasked": "1234-56**-****-7890"$simulated
            }
            """.trimIndent()
    }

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
