package com.gijun.fds.fakepg.payment

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.contracts.FdsTopics
import com.gijun.fds.contracts.message.TransactionAuthorizedV1
import com.gijun.fds.fakepg.FakePgTestDatabase
import com.gijun.fds.fakepg.fakePgModule
import com.gijun.fds.fakepg.id.EventIdGenerator
import com.gijun.fds.fakepg.id.TxnIdGenerator
import com.gijun.fds.fakepg.kafka.AuthorizedEventPublisher
import com.gijun.fds.fakepg.persistence.FakePgDatabase
import com.gijun.fds.fakepg.persistence.PaymentStore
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
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.apache.kafka.clients.producer.MockProducer
import org.apache.kafka.common.serialization.StringSerializer

class PaymentApiTest :
    FunSpec({
        val now = Instant.parse("2026-10-18T03:00:00Z")
        val clock = Clock.fixed(now, ZoneOffset.UTC)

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

        suspend fun HttpResponse.txnId(): String =
            ContractJson.mapper
                .readTree(bodyAsText())
                .get("txnId")
                .asString()

        fun MockProducer<String, String>.event(index: Int): TransactionAuthorizedV1 =
            ContractJson.readEnvelope<TransactionAuthorizedV1>(history()[index].value()).payload

        suspend fun MockProducer<String, String>.awaitSends(count: Int) {
            withTimeout(5_000) { while (history().size < count) delay(10) }
        }

        fun withFakePg(
            producer: MockProducer<String, String>,
            block: suspend ApplicationTestBuilder.(FakePgDatabase) -> Unit,
        ) {
            testApplication {
                val database = FakePgTestDatabase.migrated()
                try {
                    application {
                        fakePgModule(
                            PaymentAuthorization(
                                store = PaymentStore(database),
                                publisher = AuthorizedEventPublisher(producer, EventIdGenerator(clock)),
                                txnIds = TxnIdGenerator(clock),
                                clock = clock,
                            ),
                        )
                    }
                    block(database)
                } finally {
                    database.close()
                }
            }
        }

        fun autoAckProducer() = MockProducer(true, null, StringSerializer(), StringSerializer())

        test("승인되면 계약 형식의 승인 이벤트가 userId 키로 한 번 발행된다") {
            val producer = autoAckProducer()
            withFakePg(producer) {
                val response = client.pay(UUID.randomUUID().toString())

                response.status shouldBe HttpStatusCode.OK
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
                envelope.payload.txnId.value shouldBe response.txnId()
                envelope.payload.amount shouldBe 1_000_000
                envelope.payload.approvedAt shouldBe now
            }
        }

        test("같은 Idempotency-Key 로 다시 보내면 같은 txnId 를 돌려주고 이벤트를 다시 발행하지 않는다") {
            val producer = autoAckProducer()
            withFakePg(producer) {
                val key = UUID.randomUUID().toString()

                val first = client.pay(key)
                val second = client.pay(key)

                second.status shouldBe HttpStatusCode.OK
                second.txnId() shouldBe first.txnId()
                producer.history() shouldHaveSize 1
            }
        }

        test("발행 ack 를 못 받으면 503 이고, 같은 키로 재시도하면 같은 txnId 로 다시 발행한다") {
            val producer = MockProducer(false, null, StringSerializer(), StringSerializer())
            withFakePg(producer) {
                val key = UUID.randomUUID().toString()

                coroutineScope {
                    val failed = async { client.pay(key) }
                    producer.awaitSends(1)
                    producer.errorNext(RuntimeException("브로커 연결 끊김"))
                    failed.await().status shouldBe HttpStatusCode.ServiceUnavailable

                    val retried = async { client.pay(key) }
                    producer.awaitSends(2)
                    producer.completeNext()
                    val response = retried.await()

                    response.status shouldBe HttpStatusCode.OK
                    producer.event(1).txnId shouldBe producer.event(0).txnId
                    response.txnId() shouldBe producer.event(1).txnId.value
                }
            }
        }

        test("simulatedApprovedAt 이 있으면 그 시각이 approvedAt 이 된다 (따라잡기 구간)") {
            val producer = autoAckProducer()
            withFakePg(producer) {
                val past = Instant.parse("2026-07-20T01:02:03Z")

                client.pay(UUID.randomUUID().toString(), body(simulatedApprovedAt = past)).status shouldBe HttpStatusCode.OK

                producer.event(0).approvedAt shouldBe past
            }
        }

        test("simulatedApprovedAt 이 미래면 400 이고 아무것도 발행하지 않는다") {
            val producer = autoAckProducer()
            withFakePg(producer) {
                val response = client.pay(UUID.randomUUID().toString(), body(simulatedApprovedAt = now.plusSeconds(1)))

                response.status shouldBe HttpStatusCode.BadRequest
                producer.history() shouldHaveSize 0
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

        test("금액이 0 이하면 400 이다") {
            val producer = autoAckProducer()
            withFakePg(producer) {
                client.pay(UUID.randomUUID().toString(), body(amount = 0)).status shouldBe HttpStatusCode.BadRequest
                producer.history() shouldHaveSize 0
            }
        }
    })
