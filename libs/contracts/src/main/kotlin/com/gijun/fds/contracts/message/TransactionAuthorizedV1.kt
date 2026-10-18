package com.gijun.fds.contracts.message

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import java.time.Instant

/**
 * `payment.transaction.authorized.v1` 페이로드 (F001 §7.1). 발행자: fake-pg, key: `userId`.
 *
 * 금액은 JSON 에서 `amount`(원 단위 정수)와 `currency`로 평평하게 나간다. 묶어서 쓸 때는 [money]를 쓴다.
 *
 * @property cardMasked 처음부터 마스킹된 값만 쓴다 (`****-****-****-1234`). 실제 카드번호는 없다
 * @property approvedAt PG 가 승인한 시각 (UTC). 탐지 윈도우는 이 이벤트 시각 기준이다
 */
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
    /** 금액 값 객체. 음수거나 통화 코드가 잘못됐으면 여기서 예외가 난다. */
    fun money(): Money = Money(amount, currency)
}
