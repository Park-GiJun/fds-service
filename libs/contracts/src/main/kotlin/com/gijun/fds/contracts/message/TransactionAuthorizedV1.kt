package com.gijun.fds.contracts.message

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import java.time.Instant

data class TransactionAuthorizedV1(
    val txnId: TxnId,
    val userId: UserId,
    val cardMasked: String,
    val merchantId: String,
    val mcc: String,
    val amount: Long,
    val currency: String,
    val channel: String,
    val country: String,
    val approvedAt: Instant,
) {
    fun money(): Money = Money(amount, currency)
}
