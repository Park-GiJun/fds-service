package com.gijun.fds.fakepg.domain.payment.service

import com.gijun.fds.fakepg.shared.domain.exception.InvalidPaymentRequestException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll
import java.time.Instant
import java.time.temporal.ChronoUnit

class ApprovalTimeTest :
    FunSpec({
        val now = Instant.parse("2026-11-10T03:12:45.123456789Z")

        test("simulatedApprovedAt 이 없으면 현재 시각을 마이크로초로 잘라 쓴다") {
            ApprovalTime.resolve(simulatedApprovedAt = null, now = now) shouldBe
                Instant.parse("2026-11-10T03:12:45.123456Z")
        }

        test("과거 simulatedApprovedAt 은 그 값을 마이크로초로 잘라 쓴다") {
            val simulated = Instant.parse("2026-08-12T09:00:00.987654321Z")

            ApprovalTime.resolve(simulatedApprovedAt = simulated, now = now) shouldBe
                Instant.parse("2026-08-12T09:00:00.987654Z")
        }

        test("simulatedApprovedAt 이 현재 시각과 같으면 받는다") {
            ApprovalTime.resolve(simulatedApprovedAt = now, now = now) shouldBe now.truncatedTo(ChronoUnit.MICROS)
        }

        test("simulatedApprovedAt 이 현재 시각보다 1 나노초라도 미래면 거부한다") {
            shouldThrow<InvalidPaymentRequestException> {
                ApprovalTime.resolve(simulatedApprovedAt = now.plusNanos(1), now = now)
            }
        }

        test("과거 시각이면 결과는 언제나 마이크로초 단위다") {
            val nowNanos = now.epochSecond * 1_000_000_000L + now.nano

            checkAll(Arb.long(0L..nowNanos)) { nanos ->
                val resolved = ApprovalTime.resolve(simulatedApprovedAt = Instant.EPOCH.plusNanos(nanos), now = now)

                resolved.nano % 1_000 shouldBe 0
                resolved.truncatedTo(ChronoUnit.MICROS) shouldBe resolved
            }
        }
    })
