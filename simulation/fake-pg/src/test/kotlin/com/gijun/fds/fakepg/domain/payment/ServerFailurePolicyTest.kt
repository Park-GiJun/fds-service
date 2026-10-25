package com.gijun.fds.fakepg.domain.payment

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.ints.shouldBeInRange
import io.kotest.matchers.shouldBe
import kotlin.random.Random

class ServerFailurePolicyTest :
    FunSpec({
        test("비율이 0 이면 한 번도 걸리지 않는다") {
            val policy = ServerFailurePolicy(0.0, Random(1))

            List(10_000) { policy.isFailing() }.count { it } shouldBe 0
        }

        test("비율이 1 이면 항상 걸린다") {
            val policy = ServerFailurePolicy(1.0, Random(1))

            List(10_000) { policy.isFailing() }.all { it } shouldBe true
        }

        test("0.1% 이면 seed 고정 10만 번 중 대략 100 번 걸린다") {
            val policy = ServerFailurePolicy(0.001, Random(42))

            List(100_000) { policy.isFailing() }.count { it } shouldBeInRange 50..150
        }

        test("0 보다 작거나 1 보다 큰 비율은 거부한다") {
            shouldThrow<IllegalArgumentException> { ServerFailurePolicy(-0.1, Random(1)) }
            shouldThrow<IllegalArgumentException> { ServerFailurePolicy(1.1, Random(1)) }
        }
    })
