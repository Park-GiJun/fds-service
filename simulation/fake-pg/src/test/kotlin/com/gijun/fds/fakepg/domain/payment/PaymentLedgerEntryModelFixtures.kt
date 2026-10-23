package com.gijun.fds.fakepg.domain.payment

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import java.time.Instant
import java.util.UUID

/** 원장 기록 테스트 데이터. 기본값을 두고 필요한 필드만 `copy()`로 바꾼다 (code-convention §9.2). */
object PaymentLedgerEntryModelFixtures {
    val IDEMPOTENCY_KEY: UUID = UUID.fromString("0f8fad5b-d9cb-469f-a165-70867728950e")
    val TXN_ID = TxnId("pg_01JB0000000000000000000000")
    val USER_ID = UserId("u_000001")
    val APPROVED_AT: Instant = Instant.parse("2026-10-22T03:15:30.123456Z")

    val authorized =
        PaymentLedgerEntryModel(
            idempotencyKey = IDEMPOTENCY_KEY,
            entryType = PaymentLedgerEntryType.AUTHORIZED,
            txnId = TXN_ID,
            userId = USER_ID,
            money = Money.krw(35_000),
            approvedAt = APPROVED_AT,
        )

    val published = authorized.copy(entryType = PaymentLedgerEntryType.PUBLISHED)

    val declined = authorized.copy(entryType = PaymentLedgerEntryType.DECLINED, txnId = null, approvedAt = null)
}
