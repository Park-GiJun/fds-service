package com.gijun.fds.fakepg.domain.payment

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.USER_ID

/** 결제 요청 테스트 데이터. 원장 픽스처(`PaymentLedgerEntryModelFixtures.authorized`)와 같은 사용자·금액이다. */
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
