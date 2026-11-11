package com.gijun.fds.fakepg.domain.payment.model

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.fakepg.domain.payment.enums.Channel
import com.gijun.fds.fakepg.domain.payment.enums.PaymentLedgerEntryType
import java.time.Instant
import java.util.UUID

object PaymentFixtures {
    val IDEMPOTENCY_KEY: UUID = UUID.fromString("0192f3a4-5b6c-7d8e-9f01-23456789abcd")
    val OTHER_IDEMPOTENCY_KEY: UUID = UUID.fromString("0192f3a4-5b6c-7d8e-9f01-000000000000")
    val USER_ID = UserId("u_smoke_000001")
    val MONEY = Money.krw(25_000)
    val TXN_ID = TxnId("pg_01M71Q3723ABCDEFGHJKMNPQRS")
    val APPROVED_AT: Instant = Instant.parse("2026-11-10T03:12:45.123456Z")

    fun request(
        userId: UserId = USER_ID,
        merchantId: String = "m_smoke_0001",
        mcc: String = "5411",
        money: Money = MONEY,
        channel: Channel = Channel.ONLINE,
        country: String = "KR",
        cardMasked: String = "1234-****-****-5678",
        simulatedApprovedAt: Instant? = null,
    ): PaymentRequestModel =
        PaymentRequestModel(
            userId = userId,
            merchantId = merchantId,
            mcc = mcc,
            money = money,
            channel = channel,
            country = country,
            cardMasked = cardMasked,
            simulatedApprovedAt = simulatedApprovedAt,
        )

    fun entry(
        type: PaymentLedgerEntryType,
        idempotencyKey: UUID = IDEMPOTENCY_KEY,
        txnId: TxnId = TXN_ID,
        userId: UserId = USER_ID,
        money: Money = MONEY,
        approvedAt: Instant? = APPROVED_AT,
    ): PaymentLedgerEntryModel =
        PaymentLedgerEntryModel(
            idempotencyKey = idempotencyKey,
            type = type,
            txnId = txnId,
            userId = userId,
            money = money,
            approvedAt = approvedAt,
        )

    fun authorized(): PaymentLedgerEntryModel = entry(PaymentLedgerEntryType.AUTHORIZED)

    fun published(): PaymentLedgerEntryModel = entry(PaymentLedgerEntryType.PUBLISHED)
}
