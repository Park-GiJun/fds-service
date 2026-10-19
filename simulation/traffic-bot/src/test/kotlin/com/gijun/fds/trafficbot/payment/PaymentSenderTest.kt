package com.gijun.fds.trafficbot.payment

import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.trafficbot.TrafficBotFixtures
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import java.time.Instant
import java.util.UUID

class PaymentSenderTest :
    FunSpec({
        val approvedAt = Instant.parse("2026-08-01T10:00:00Z")
        val request =
            PaymentRequest(
                userId = "u_000001",
                merchantId = "m_0001",
                mcc = "5814",
                amount = 8_000,
                currency = "KRW",
                channel = "OFFLINE",
                country = "KR",
                cardMasked = "****-****-****-1234",
            )

        class ScriptedClient(
            vararg responses: PaymentResponse,
        ) : FakePgClient {
            private val script = ArrayDeque(responses.toList())
            val keys = mutableListOf<UUID>()

            override suspend fun requestPayment(
                idempotencyKey: UUID,
                request: PaymentRequest,
            ): PaymentResponse {
                keys += idempotencyKey
                return script.removeFirst()
            }

            override suspend fun getFaults(): FaultsStatus = FaultsStatus(false)
        }

        val retry = TrafficBotFixtures.settings().retry

        test("503 뒤 200 이면 같은 Idempotency-Key 로 재시도해 승인을 돌려준다") {
            val client = ScriptedClient(PaymentResponse.Unavailable("HTTP 503"), PaymentResponse.Approved(TxnId("pg_1"), approvedAt))
            val key = UUID.randomUUID()

            PaymentSender(client, retry).send(key, request) shouldBe PaymentResult.Approved(TxnId("pg_1"), approvedAt)
            client.keys shouldBe listOf(key, key)
        }

        test("재시도를 다 써도 응답이 없으면 실패로 끝낸다") {
            val client = ScriptedClient(*Array(retry.maxAttempts) { PaymentResponse.Unavailable("timeout") })
            PaymentSender(client, retry).send(UUID.randomUUID(), request) shouldBe PaymentResult.Failed
            client.keys shouldHaveSize retry.maxAttempts
        }

        test("402 와 400 은 재시도하지 않는다") {
            val declined = ScriptedClient(PaymentResponse.Declined("PAYMENT_DECLINED"))
            PaymentSender(declined, retry).send(UUID.randomUUID(), request) shouldBe PaymentResult.Declined
            declined.keys shouldHaveSize 1

            val invalid = ScriptedClient(PaymentResponse.Invalid(400, "{}"))
            PaymentSender(invalid, retry).send(UUID.randomUUID(), request) shouldBe PaymentResult.Failed
            invalid.keys shouldHaveSize 1
        }
    })
