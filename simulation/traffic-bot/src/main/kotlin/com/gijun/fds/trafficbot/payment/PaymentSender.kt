package com.gijun.fds.trafficbot.payment

import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.trafficbot.config.TrafficBotSettings.RetrySettings
import io.github.oshai.kotlinlogging.KotlinLogging
import java.time.Instant
import java.util.UUID
import kotlinx.coroutines.delay

private val log = KotlinLogging.logger {}

/**
 * 결제 1건을 최종 결과가 나올 때까지 보낸다 (SIM001 §6.1).
 *
 * - 503·타임아웃·연결 실패는 **같은 `Idempotency-Key`로** 지수 백오프 재시도한다. fake-pg 가 같은 `txnId`로 묶는다.
 * - 402 는 거절, 400 은 봇 버그다. 둘 다 재시도하지 않는다.
 * - 재시도를 포기하면 실패로 센다. fake-pg 에 `AUTHORIZED`만 남아 이벤트가 나갔을 수 있다 → 리포트의 `UNKNOWN` (§6.1).
 */
class PaymentSender(
    private val client: FakePgClient,
    private val retry: RetrySettings,
) {
    suspend fun send(
        idempotencyKey: UUID,
        request: PaymentRequest,
    ): PaymentResult {
        var backoffMs = retry.initialBackoffMs
        repeat(retry.maxAttempts) { attempt ->
            when (val response = client.requestPayment(idempotencyKey, request)) {
                is PaymentResponse.Approved -> {
                    return PaymentResult.Approved(response.txnId, response.approvedAt)
                }

                is PaymentResponse.Declined -> {
                    return PaymentResult.Declined
                }

                is PaymentResponse.Invalid -> {
                    log.error { "fake-pg 가 결제 요청을 거부했다 (봇 버그) status=${response.status} userId=${request.userId} body=${response.body}" }
                    return PaymentResult.Failed
                }

                is PaymentResponse.Unavailable -> {
                    if (attempt == retry.maxAttempts - 1) {
                        log.warn { "결제 재시도 포기 userId=${request.userId} attempts=${retry.maxAttempts} reason=${response.reason}" }
                        return PaymentResult.Failed
                    }
                    log.debug { "결제 재시도 userId=${request.userId} attempt=${attempt + 1} reason=${response.reason}" }
                    delay(backoffMs)
                    backoffMs = minOf(retry.maxBackoffMs, backoffMs * 2)
                }
            }
        }
        error("재시도 루프가 결과 없이 끝났다") // maxAttempts ≥ 1 이라 오지 않는다
    }
}

/** 결제 1건의 최종 결과. */
sealed interface PaymentResult {
    data class Approved(
        val txnId: TxnId,
        val approvedAt: Instant,
    ) : PaymentResult

    data object Declined : PaymentResult

    data object Failed : PaymentResult
}
