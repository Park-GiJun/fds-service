package com.gijun.fds.trafficbot.payment

import com.gijun.fds.contracts.vo.TxnId
import java.time.Instant
import java.util.UUID

/** fake-pg HTTP API (SIM001 §6.1 · §6.3). 재시도는 하지 않는다. 응답을 분류해 돌려줄 뿐이다 ([PaymentSender]가 재시도한다). */
interface FakePgClient {
    /** 결제 요청 1회. 네트워크 오류·타임아웃은 예외가 아니라 [PaymentResponse.Unavailable]로 돌려준다. */
    suspend fun requestPayment(
        idempotencyKey: UUID,
        request: PaymentRequest,
    ): PaymentResponse

    /** 장애 주입 상태 (`GET /api/fakepg/faults`). 실패하면 예외를 던진다. */
    suspend fun getFaults(): FaultsStatus
}

/** fake-pg 결제 응답 분류. */
sealed interface PaymentResponse {
    /** 200. 이 뒤에만 정답을 발행한다 (§4.2). */
    data class Approved(
        val txnId: TxnId,
        val approvedAt: Instant,
    ) : PaymentResponse

    /** 402 `PAYMENT_DECLINED`. 이벤트도 정답도 없다. 같은 키로 다시 보내도 거절이라 재시도하지 않는다. */
    data class Declined(
        val code: String,
    ) : PaymentResponse

    /** 400 등 4xx. 봇이 계약에 어긋난 요청을 보냈다 (버그). 재시도하지 않는다. */
    data class Invalid(
        val status: Int,
        val body: String,
    ) : PaymentResponse

    /** 503·5xx·타임아웃·연결 실패. 같은 `Idempotency-Key`로 재시도한다. */
    data class Unavailable(
        val reason: String,
    ) : PaymentResponse
}

/** @property anyEnabled 장애 주입이 하나라도 켜져 있는가 → 실행 명세 `faultsEnabled` */
data class FaultsStatus(
    val anyEnabled: Boolean,
)
