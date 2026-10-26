package com.gijun.fds.contracts

import com.gijun.fds.contracts.message.EligibilitySpecV1
import com.gijun.fds.contracts.message.GroundTruthRecordedV1
import com.gijun.fds.contracts.message.PersonaSpecV1
import com.gijun.fds.contracts.message.RunStartedV1
import com.gijun.fds.contracts.message.TransactionAuthorizedV1
import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.contracts.vo.SimulationPhase
import com.gijun.fds.contracts.vo.TxnId
import com.gijun.fds.contracts.vo.UserId
import io.kotest.assertions.throwables.shouldThrowAny
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.time.Instant

class ContractSnapshotTest :
    FunSpec({
        val authorized =
            EventEnvelope.forTopic(
                topic = FdsTopics.TRANSACTION_AUTHORIZED_V1,
                eventId = "0192f0c4-7a1e-7000-8000-000000000001",
                occurredAt = Instant.parse("2026-10-16T05:12:33.120Z"),
                producer = "fake-pg",
                payload =
                    TransactionAuthorizedV1(
                        txnId = TxnId("pg_01JAH7Q4ZK3V9X2M5N8P6R1T0W"),
                        userId = UserId("u_000123"),
                        cardMasked = "****-****-****-1234",
                        merchantId = "m_0042",
                        mcc = "5732",
                        amount = 1_000_000,
                        currency = "KRW",
                        channel = "ONLINE",
                        country = "KR",
                        approvedAt = Instant.parse("2026-10-16T05:12:33.120Z"),
                    ),
            )

        fun snapshot(topic: String): String =
            requireNotNull(ContractSnapshotTest::class.java.getResource("/snapshots/$topic.json")) {
                "스냅샷 파일이 없다: snapshots/$topic.json"
            }.readText()

        test("payment.transaction.authorized.v1 직렬화 결과가 스냅샷과 같다") {
            val actual = ContractJson.mapper.readTree(ContractJson.write(authorized))
            val expected = ContractJson.mapper.readTree(snapshot(FdsTopics.TRANSACTION_AUTHORIZED_V1))

            actual shouldBe expected
        }

        test("스냅샷을 읽으면 원래 이벤트와 같다") {
            val read = ContractJson.readEnvelope<TransactionAuthorizedV1>(snapshot(FdsTopics.TRANSACTION_AUTHORIZED_V1))

            read shouldBe authorized
        }

        test("모르는 필드가 추가돼도 읽는다 (필드 추가만 허용하는 호환 규칙)") {
            val withExtra =
                snapshot(FdsTopics.TRANSACTION_AUTHORIZED_V1)
                    .replace("\"country\": \"KR\",", "\"country\": \"KR\", \"newField\": \"x\",")

            ContractJson.readEnvelope<TransactionAuthorizedV1>(withExtra).payload shouldBe authorized.payload
        }

        test("필수 필드가 빠지면 읽지 못한다") {
            val withoutAmount = snapshot(FdsTopics.TRANSACTION_AUTHORIZED_V1).replace("\"amount\": 1000000,", "")

            shouldThrowAny { ContractJson.readEnvelope<TransactionAuthorizedV1>(withoutAmount) }
        }

        test("금액이 null 이면 0 으로 바꿔 읽지 않고 실패한다") {
            val nullAmount = snapshot(FdsTopics.TRANSACTION_AUTHORIZED_V1).replace("\"amount\": 1000000", "\"amount\": null")

            shouldThrowAny { ContractJson.readEnvelope<TransactionAuthorizedV1>(nullAmount) }
        }

        test("userId 가 빈 문자열이면 읽지 못한다") {
            val blankUser = snapshot(FdsTopics.TRANSACTION_AUTHORIZED_V1).replace("\"u_000123\"", "\"\"")

            shouldThrowAny { ContractJson.readEnvelope<TransactionAuthorizedV1>(blankUser) }
        }

        val groundTruth =
            EventEnvelope.forTopic(
                topic = FdsTopics.GROUND_TRUTH_RECORDED_V1,
                eventId = "0192f0c4-7a1e-7000-8000-000000000002",
                occurredAt = Instant.parse("2026-10-16T05:12:33.500Z"),
                producer = "traffic-bot",
                payload =
                    GroundTruthRecordedV1(
                        runId = "0192f0c0-0000-7000-8000-000000000001",
                        phase = SimulationPhase.CATCH_UP,
                        txnId = TxnId("pg_01JAH7Q4ZK3V9X2M5N8P6R1T0W"),
                        scenario = Scenario.SPIKE_10X,
                        expectedAnomaly = true,
                    ),
            )

        val runStarted =
            EventEnvelope.forTopic(
                topic = FdsTopics.RUN_STARTED_V1,
                eventId = "0192f0c4-7a1e-7000-8000-000000000003",
                occurredAt = Instant.parse("2026-10-16T05:00:00Z"),
                producer = "traffic-bot",
                payload =
                    RunStartedV1(
                        runId = "0192f0c0-0000-7000-8000-000000000001",
                        seed = 42,
                        t0 = Instant.parse("2026-10-16T05:00:00Z"),
                        catchUpDays = 90,
                        catchUpTps = 500,
                        userCount = 10_000,
                        newUserPercent = 5,
                        eligibility = EligibilitySpecV1(minCount = 10, minSpanDays = 7, windowDays = 90),
                        personas =
                            listOf(
                                PersonaSpecV1("OFFICE_WORKER", 40, 25_000, 0.7, 0.7, emptyList()),
                                PersonaSpecV1("SUBSCRIBER", 15, 9_900, 0.0, 0.2, listOf(9_900, 14_900)),
                            ),
                        scenarioQuantities = mapOf(Scenario.SPIKE_10X to 300, Scenario.DRIFT to 100),
                        startedAt = Instant.parse("2026-10-16T05:00:00Z"),
                    ),
            )

        test("sim.ground-truth.recorded.v1 직렬화 결과가 스냅샷과 같고 다시 읽으면 같다") {
            val json = snapshot(FdsTopics.GROUND_TRUTH_RECORDED_V1)

            ContractJson.mapper.readTree(ContractJson.write(groundTruth)) shouldBe ContractJson.mapper.readTree(json)
            ContractJson.readEnvelope<GroundTruthRecordedV1>(json) shouldBe groundTruth
        }

        test("sim.run.started.v1 직렬화 결과가 스냅샷과 같고 다시 읽으면 같다") {
            val json = snapshot(FdsTopics.RUN_STARTED_V1)

            ContractJson.mapper.readTree(ContractJson.write(runStarted)) shouldBe ContractJson.mapper.readTree(json)
            ContractJson.readEnvelope<RunStartedV1>(json) shouldBe runStarted
        }

        test("정답의 expectedAnomaly 는 시나리오의 기대 결과와 같다 (F001 §9)") {
            Scenario.entries.filter { it.isExpectedAnomaly } shouldBe listOf(Scenario.SPIKE_10X, Scenario.COLD_LARGE)
        }
    })
