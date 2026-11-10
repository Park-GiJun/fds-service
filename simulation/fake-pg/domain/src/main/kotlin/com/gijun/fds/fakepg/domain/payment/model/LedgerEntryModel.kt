package com.gijun.fds.fakepg.domain.payment.model

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.fakepg.domain.payment.enums.EntryType
import java.time.Instant
import java.util.UUID

data class LedgerEntryModel(
    val idempotencyKey: UUID,
    val entryType: EntryType,
    val txnId: TxnId?,
    val userId: UserId,
    val money: Money,
    val approvedAt: Instant?,
)
