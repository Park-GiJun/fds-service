package com.gijun.fds.fakepg.domain.payment

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.USER_ID

object PaymentModelFixtures {
    val payment =
        PaymentModel(
            userId = USER_ID,
            merchantId = "m_000010",
            mcc = "5411",
            money = Money.krw(35_000),
            channel = "ONLINE",
            country = "KR",
            cardMasked = "1234-56**-****-7890",
            simulatedApprovedAt = null,
        )
}
