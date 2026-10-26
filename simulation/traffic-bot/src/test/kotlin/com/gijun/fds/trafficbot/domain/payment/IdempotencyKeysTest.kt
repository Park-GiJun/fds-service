package com.gijun.fds.trafficbot.domain.payment

import com.gijun.fds.contracts.vo.UserId
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import java.util.UUID

class IdempotencyKeysTest :
    FunSpec({
        val runId = UUID.fromString("019a1f2e-0000-7000-8000-000000000001")
        val otherRunId = UUID.fromString("019a1f2e-0000-7000-8000-000000000002")
        val user = UserId("u_000001")

        test("같은 입력이면 같은 키다") {
            IdempotencyKeys(42, runId).of(user, 3) shouldBe IdempotencyKeys(42, runId).of(user, 3)
        }

        test("seed · runId · 사용자 · 순번 중 하나라도 다르면 다른 키다") {
            val key = IdempotencyKeys(42, runId).of(user, 3)

            IdempotencyKeys(43, runId).of(user, 3) shouldNotBe key
            IdempotencyKeys(42, otherRunId).of(user, 3) shouldNotBe key
            IdempotencyKeys(42, runId).of(UserId("u_000002"), 3) shouldNotBe key
            IdempotencyKeys(42, runId).of(user, 4) shouldNotBe key
        }

        test("fake-pg 가 받는 36자 정식 UUID 문자열이다") {
            IdempotencyKeys(42, runId).of(user, 0).toString().length shouldBe 36
        }

        test("음수 순번은 거부한다") {
            shouldThrow<IllegalArgumentException> { IdempotencyKeys(42, runId).of(user, -1) }
        }
    })
