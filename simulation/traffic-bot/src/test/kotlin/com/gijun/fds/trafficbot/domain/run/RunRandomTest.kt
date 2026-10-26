package com.gijun.fds.trafficbot.domain.run

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

class RunRandomTest :
    FunSpec({
        test("같은 seed 와 index 면 같은 수열이다") {
            val first = RunRandom(42).forUser(7)
            val second = RunRandom(42).forUser(7)

            List(5) { first.nextLong() } shouldBe List(5) { second.nextLong() }
        }

        test("다른 사용자를 먼저 꺼내도 사용자 수열은 바뀌지 않는다") {
            val expected = RunRandom(42).forUser(3).nextLong()
            val random = RunRandom(42)
            random.forUser(9).nextLong()

            random.forUser(3).nextLong() shouldBe expected
        }

        test("스트림끼리 겹치지 않는다") {
            val random = RunRandom(42)

            setOf(
                random.forPopulation().nextLong(),
                random.forPlan().nextLong(),
                random.forUser(0).nextLong(),
                random.forRealtime().nextLong(),
            ).size shouldBe 4
        }

        test("seed 가 다르면 수열이 다르다") {
            RunRandom(1).forUser(0).nextLong() shouldNotBe RunRandom(2).forUser(0).nextLong()
        }

        test("음수 index 는 거부한다") {
            shouldThrow<IllegalArgumentException> { RunRandom(42).forUser(-1) }
        }
    })
