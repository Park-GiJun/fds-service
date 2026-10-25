package com.gijun.fds.fakepg.domain.payment

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import io.kotest.matchers.string.shouldStartWith
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.random.Random

class TxnIdGeneratorTest :
    FunSpec({
        fun generatorAt(
            instant: String,
            seed: Int = 1,
        ) = TxnIdGenerator(Clock.fixed(Instant.parse(instant), ZoneOffset.UTC), Random(seed))

        test("pg_ 뒤에 Crockford base32 26자 ULID 가 온다") {
            val txnId = generatorAt("2026-10-25T00:00:00Z").next().value

            txnId shouldStartWith "pg_"
            txnId.removePrefix("pg_") shouldMatch Regex("[0-9A-HJKMNP-TV-Z]{26}")
        }

        test("앞 10자는 ms 시각이다 (ULID 명세의 예: 1469918176385 → 01ARYZ6S41)") {
            generatorAt("2016-07-30T22:36:16.385Z").next().value.substring(3, 13) shouldBe "01ARYZ6S41"
        }

        test("시각이 다르면 시각순으로 정렬된다") {
            val earlier = generatorAt("2026-10-25T00:00:00.001Z", seed = 9).next().value
            val later = generatorAt("2026-10-25T00:00:00.002Z", seed = 1).next().value

            (earlier < later) shouldBe true
        }

        test("같은 시각이라도 연달아 만들면 서로 다르다") {
            val generator = generatorAt("2026-10-25T00:00:00Z")

            List(1_000) { generator.next() }.toSet().size shouldBe 1_000
        }
    })
