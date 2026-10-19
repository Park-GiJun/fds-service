package com.gijun.fds.trafficbot.id

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

class IdempotencyKeyGeneratorTest :
    FunSpec({
        val runA = "0199f000-0000-7000-8000-000000000001"
        val runB = "0199f000-0000-7000-8000-000000000002"

        test("같은 실행·사용자·순번이면 같은 키다 (재시도는 같은 키)") {
            IdempotencyKeyGenerator(42, runA).keyOf(3, 7) shouldBe IdempotencyKeyGenerator(42, runA).keyOf(3, 7)
        }

        test("순번·사용자·실행이 다르면 키가 다르다") {
            val keys = IdempotencyKeyGenerator(42, runA)
            keys.keyOf(3, 7) shouldNotBe keys.keyOf(3, 8)
            keys.keyOf(3, 7) shouldNotBe keys.keyOf(4, 7)
            // 같은 seed 로 다시 돌려도 fake-pg 원장의 이전 실행 기록과 겹치지 않는다
            IdempotencyKeyGenerator(42, runB).keyOf(3, 7) shouldNotBe keys.keyOf(3, 7)
        }

        test("키는 RFC 9562 형식의 UUID 다") {
            val key = IdempotencyKeyGenerator(42, runA).keyOf(0, 0)
            key.version() shouldBe 4
            key.variant() shouldBe 2
        }
    })
