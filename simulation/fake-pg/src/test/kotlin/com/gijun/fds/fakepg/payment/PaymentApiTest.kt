package com.gijun.fds.fakepg.payment

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.contracts.FdsTopics
import com.gijun.fds.contracts.message.TransactionAuthorizedV1
import com.gijun.fds.fakepg.FakePgTestApp.autoAckProducer
import com.gijun.fds.fakepg.FakePgTestApp.eventually
import com.gijun.fds.fakepg.FakePgTestApp.ledgerRows
import com.gijun.fds.fakepg.FakePgTestApp.manualAckProducer
import com.gijun.fds.fakepg.FakePgTestApp.now
import com.gijun.fds.fakepg.FakePgTestApp.withFakePg
import com.gijun.fds.fakepg.fault.FaultInjector
import com.gijun.fds.fakepg.fault.FaultSettings
import com.gijun.fds.fakepg.fault.ReorderFault
import com.gijun.fds.fakepg.ledger.PaymentLedgerEntryType
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import io.ktor.client.HttpClient
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import java.time.Instant
import java.util.UUID
import kotlin.random.Random
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import org.apache.kafka.clients.producer.MockProducer
import tools.jackson.databind.JsonNode

class PaymentApiTest :
    FunSpec({
        fun body(
            amount: Long = 1_000_000,
            simulatedApprovedAt: Instant? = null,
        ): String =
            """
            {"userId":"u_000123","merchantId":"m_0042","mcc":"5732","amount":$amount,"currency":"KRW",
             "channel":"ONLINE","country":"KR","cardMasked":"****-****-****-1234"
             ${simulatedApprovedAt?.let { ""","simulatedApprovedAt":"$it"""" } ?: ""}}
            """.trimIndent()

        suspend fun HttpClient.pay(
            key: String?,
            json: String = body(),
        ): HttpResponse =
            post("/v1/payments") {
                key?.let { header("Idempotency-Key", it) }
                contentType(ContentType.Application.Json)
                setBody(json)
            }

        suspend fun HttpResponse.json(): JsonNode = ContractJson.mapper.readTree(bodyAsText())

        suspend fun HttpResponse.txnId(): String = json().get("txnId").asString()

        fun MockProducer<String, String>.event(index: Int): TransactionAuthorizedV1 =
            ContractJson.readEnvelope<TransactionAuthorizedV1>(history()[index].value()).payload

        fun faultsWith(settings: FaultSettings) = FaultInjector(Random(1)).also { it.replace(settings) }

        test("승인되면 계약 형식의 승인 이벤트가 userId 키로 한 번 발행되고 응답에 txnId · APPROVED · approvedAt 이 있다") {
            val producer = autoAckProducer()
            withFakePg(producer) {
                val response = client.pay(UUID.randomUUID().toString())

                response.status shouldBe HttpStatusCode.OK
                val json = response.json()
                json.get("status").asString() shouldBe "APPROVED"
                Instant.parse(json.get("approvedAt").asString()) shouldBe now
                json.get("txnId").asString().startsWith("pg_") shouldBe true

                producer.history() shouldHaveSize 1
                val sent = producer.history().single()
                sent.topic() shouldBe FdsTopics.TRANSACTION_AUTHORIZED_V1
                sent.key() shouldBe "u_000123"
                // 레코드 timestamp 는 지정하지 않는다 (SIM001 §2.5: 발행 시각 CreateTime)
                sent.timestamp().shouldBeNull()
                val envelope = ContractJson.readEnvelope<TransactionAuthorizedV1>(sent.value())
                envelope.eventType shouldBe "payment.transaction.authorized"
                envelope.schemaVersion shouldBe 1
                envelope.producer shouldBe "fake-pg"
                envelope.occurredAt shouldBe now
                envelope.payload shouldBe
                    TransactionAuthorizedV1(
                        txnId = envelope.payload.txnId,
                        userId = envelope.payload.userId,
                        cardMasked = "****-****-****-1234",
                        merchantId = "m_0042",
                        mcc = "5732",
                        amount = 1_000_000,
                        currency = "KRW",
                        channel = "ONLINE",
                        country = "KR",
                        approvedAt = now,
                    )
                envelope.payload.txnId.value shouldBe response.txnId()
                envelope.payload.userId.value shouldBe "u_000123"
            }
        }

        test("원장에는 AUTHORIZED 다음 PUBLISHED 가 같은 txnId 로 남는다") {
            withFakePg(autoAckProducer()) { database ->
                val key = UUID.randomUUID()
                val txnId = client.pay(key.toString()).txnId()

                val rows = database.ledgerRows()

                rows.map { it.second.entryType } shouldBe listOf(PaymentLedgerEntryType.AUTHORIZED, PaymentLedgerEntryType.PUBLISHED)
                rows.forEach { (_, entry) ->
                    entry.idempotencyKey shouldBe key
                    entry.txnId?.value shouldBe txnId
                    entry.money.amount shouldBe 1_000_000
                    entry.approvedAt shouldBe now
                }
            }
        }

        test("같은 Idempotency-Key 로 다시 보내면 같은 txnId 를 돌려주고 이벤트를 다시 발행하지 않으며 원장도 늘지 않는다") {
            val producer = autoAckProducer()
            withFakePg(producer) { database ->
                val key = UUID.randomUUID().toString()

                val first = client.pay(key)
                val second = client.pay(key)

                second.status shouldBe HttpStatusCode.OK
                second.txnId() shouldBe first.txnId()
                producer.history() shouldHaveSize 1
                database.ledgerRows() shouldHaveSize 2
            }
        }

        test("발행 ack 를 못 받으면 503 이고, 같은 키로 재시도하면 같은 txnId 로 다시 발행한다. 원장은 추가만 된다") {
            val producer = manualAckProducer()
            withFakePg(producer) { database ->
                val key = UUID.randomUUID().toString()

                coroutineScope {
                    val failed = async { client.pay(key) }
                    eventually { producer.history().size >= 1 }
                    producer.errorNext(RuntimeException("브로커 연결 끊김"))
                    val failure = failed.await()
                    failure.status shouldBe HttpStatusCode.ServiceUnavailable
                    failure.json().get("code").asString() shouldBe "EVENT_PUBLISH_FAILED"

                    val afterFailure = database.ledgerRows()
                    afterFailure.map { it.second.entryType } shouldBe listOf(PaymentLedgerEntryType.AUTHORIZED)

                    val retried = async { client.pay(key) }
                    eventually { producer.history().size >= 2 }
                    producer.completeNext()
                    val response = retried.await()

                    response.status shouldBe HttpStatusCode.OK
                    producer.event(1).txnId shouldBe producer.event(0).txnId
                    response.txnId() shouldBe producer.event(1).txnId.value

                    // 앞서 읽은 행이 그대로 남아 있고, 뒤에 PUBLISHED 한 줄만 붙었다 (UPDATE 없음)
                    val afterRetry = database.ledgerRows()
                    afterRetry.take(1) shouldBe afterFailure
                    afterRetry.map { it.second.entryType } shouldBe
                        listOf(PaymentLedgerEntryType.AUTHORIZED, PaymentLedgerEntryType.PUBLISHED)
                }
            }
        }

        test("거절률에 걸리면 402 이고 이벤트가 없으며, 거절률을 꺼도 같은 키의 재시도는 같은 거절을 받는다") {
            val producer = autoAckProducer()
            val faults = faultsWith(FaultSettings.OFF.copy(declineRate = 1.0))
            withFakePg(producer, faults) { database ->
                val key = UUID.randomUUID().toString()

                val declined = client.pay(key)
                faults.replace(FaultSettings.OFF)
                val retried = client.pay(key)

                declined.status shouldBe HttpStatusCode.PaymentRequired
                declined.json().get("code").asString() shouldBe "PAYMENT_DECLINED"
                retried.status shouldBe HttpStatusCode.PaymentRequired
                producer.history() shouldHaveSize 0
                val rows = database.ledgerRows()
                rows shouldHaveSize 1
                rows.single().second.entryType shouldBe PaymentLedgerEntryType.DECLINED
                rows
                    .single()
                    .second.txnId
                    .shouldBeNull()

                // 다른 키는 승인된다
                client.pay(UUID.randomUUID().toString()).status shouldBe HttpStatusCode.OK
            }
        }

        test("중복 발행 장애에 걸리면 같은 envelope(같은 eventId)가 두 번 나간다") {
            val producer = autoAckProducer()
            withFakePg(producer, faultsWith(FaultSettings.OFF.copy(duplicateRate = 1.0))) { database ->
                client.pay(UUID.randomUUID().toString()).status shouldBe HttpStatusCode.OK

                producer.history() shouldHaveSize 2
                producer.history()[0].value() shouldBe producer.history()[1].value()
                producer.history()[0].key() shouldBe producer.history()[1].key()
                database.ledgerRows().map { it.second.entryType } shouldBe
                    listOf(PaymentLedgerEntryType.AUTHORIZED, PaymentLedgerEntryType.PUBLISHED)
            }
        }

        test("순서 뒤바뀜 장애에 걸리면 발행 전에 200 을 돌려주고, 지연 뒤에 발행하고 PUBLISHED 를 남긴다") {
            val producer = manualAckProducer()
            val faults = faultsWith(FaultSettings.OFF.copy(reorder = ReorderFault(rate = 1.0, delayMs = 300)))
            withFakePg(producer, faults) { database ->
                val response = client.pay(UUID.randomUUID().toString())

                response.status shouldBe HttpStatusCode.OK
                producer.history() shouldHaveSize 0
                database.ledgerRows().map { it.second.entryType } shouldBe listOf(PaymentLedgerEntryType.AUTHORIZED)

                eventually { producer.history().size == 1 }
                producer.event(0).txnId.value shouldBe response.txnId()
                producer.completeNext()
                eventually { database.ledgerRows().size == 2 }
                database
                    .ledgerRows()
                    .last()
                    .second.entryType shouldBe PaymentLedgerEntryType.PUBLISHED
            }
        }

        test("simulatedApprovedAt 이 있으면 그 시각이 approvedAt 이 된다 (따라잡기 구간)") {
            val producer = autoAckProducer()
            withFakePg(producer) { database ->
                val past = Instant.parse("2026-07-20T01:02:03Z")

                val response = client.pay(UUID.randomUUID().toString(), body(simulatedApprovedAt = past))

                response.status shouldBe HttpStatusCode.OK
                Instant.parse(response.json().get("approvedAt").asString()) shouldBe past
                producer.event(0).approvedAt shouldBe past
                database.ledgerRows().forEach { it.second.approvedAt shouldBe past }
            }
        }

        test("simulatedApprovedAt 이 미래면 400 이고 원장 기록도 발행도 없다") {
            val producer = autoAckProducer()
            withFakePg(producer) { database ->
                val response = client.pay(UUID.randomUUID().toString(), body(simulatedApprovedAt = now.plusSeconds(1)))

                response.status shouldBe HttpStatusCode.BadRequest
                response.json().get("code").asString() shouldBe "INVALID_PAYMENT_REQUEST"
                producer.history() shouldHaveSize 0
                database.ledgerRows() shouldHaveSize 0
            }
        }

        test("Idempotency-Key 가 없거나 UUID 가 아니면 400 이다") {
            val producer = autoAckProducer()
            withFakePg(producer) {
                client.pay(key = null).status shouldBe HttpStatusCode.BadRequest
                client.pay(key = "not-a-uuid").status shouldBe HttpStatusCode.BadRequest
                producer.history() shouldHaveSize 0
            }
        }

        test("금액이 0 이하이거나 본문이 깨지면 400 이다") {
            val producer = autoAckProducer()
            withFakePg(producer) {
                client.pay(UUID.randomUUID().toString(), body(amount = 0)).status shouldBe HttpStatusCode.BadRequest
                client.pay(UUID.randomUUID().toString(), """{"userId":"u_000123"}""").status shouldBe HttpStatusCode.BadRequest
                producer.history() shouldHaveSize 0
            }
        }

        test("같은 키로 동시에 보내도 txnId 는 하나고 판정 기록도 하나다") {
            val producer = autoAckProducer()
            withFakePg(producer) { database ->
                val key = UUID.randomUUID().toString()

                val responses = coroutineScope { List(8) { async { client.pay(key) } }.map { it.await() } }

                responses.forEach { it.status shouldBe HttpStatusCode.OK }
                responses.map { it.txnId() }.toSet() shouldHaveSize 1
                val types = database.ledgerRows().map { it.second.entryType }
                types.count { it == PaymentLedgerEntryType.AUTHORIZED } shouldBe 1
                types.count { it == PaymentLedgerEntryType.PUBLISHED } shouldBe 1
            }
        }
    })
