package com.gijun.fds.fakepg.fault

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.doubles.plusOrMinus
import io.kotest.matchers.nulls.shouldBeNull
import io.kotest.matchers.shouldBe
import kotlin.random.Random

class FaultInjectorTest :
    FunSpec({
        test("기본값은 전부 꺼짐이라 아무 장애도 걸리지 않는다") {
            val faults = FaultInjector(Random(1))

            faults.settings().anyEnabled shouldBe false
            repeat(1_000) {
                faults.shouldDecline() shouldBe false
                faults.shouldDuplicate() shouldBe false
                faults.reorderDelayMs().shouldBeNull()
                faults.responseDelayMs() shouldBe 0
            }
        }

        test("비율 1 은 항상 걸린다") {
            val faults = FaultInjector(Random(1))
            faults.replace(
                FaultSettings.OFF.copy(declineRate = 1.0, duplicateRate = 1.0, reorder = ReorderFault(rate = 1.0, delayMs = 300)),
            )

            repeat(1_000) {
                faults.shouldDecline() shouldBe true
                faults.shouldDuplicate() shouldBe true
                faults.reorderDelayMs() shouldBe 300
            }
        }

        test("FIXED 지연은 항상 평균값이다") {
            val faults = FaultInjector(Random(1))
            faults.replace(FaultSettings.OFF.copy(latency = LatencyFault(LatencyDistribution.FIXED, meanMs = 250)))

            faults.responseDelayMs() shouldBe 250
            faults.settings().anyEnabled shouldBe true
        }

        test("EXPONENTIAL 지연의 표본 평균은 meanMs 에 가깝다") {
            val faults = FaultInjector(Random(42))
            faults.replace(FaultSettings.OFF.copy(latency = LatencyFault(LatencyDistribution.EXPONENTIAL, meanMs = 100)))

            val samples = List(20_000) { faults.responseDelayMs() }

            samples.all { it >= 0 } shouldBe true
            samples.average() shouldBe (100.0 plusOrMinus 5.0)
        }

        test("비율 0.3 은 대략 30% 걸린다") {
            val faults = FaultInjector(Random(7))
            faults.replace(FaultSettings.OFF.copy(declineRate = 0.3))

            val hits = (1..20_000).count { faults.shouldDecline() }

            hits / 20_000.0 shouldBe (0.3 plusOrMinus 0.02)
        }

        test("비율이 [0, 1] 밖이거나 ms 가 음수면 설정을 만들 수 없다") {
            shouldThrow<IllegalArgumentException> { FaultSettings.OFF.copy(declineRate = 1.1) }
            shouldThrow<IllegalArgumentException> { FaultSettings.OFF.copy(duplicateRate = -0.1) }
            shouldThrow<IllegalArgumentException> { FaultSettings.OFF.copy(declineRate = Double.NaN) }
            shouldThrow<IllegalArgumentException> { ReorderFault(rate = 0.5, delayMs = -1) }
            shouldThrow<IllegalArgumentException> { LatencyFault(LatencyDistribution.FIXED, meanMs = -1) }
        }
    })
