package com.gijun.fds.fakepg.domain.payment.service

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.comparables.shouldBeLessThan
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldMatch
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.random.Random

class TxnIdGeneratorTest :
    FunSpec({
        val now = Instant.parse("2026-11-10T03:12:45.123Z")

        fun generator(
            at: Instant = now,
            seed: Int = 42,
        ) = TxnIdGenerator(Clock.fixed(at, ZoneOffset.UTC), Random(seed))

        test("txnId 는 pg_ 와 Crockford base32 26자 ULID 다") {
            generator().next().value shouldMatch Regex("^pg_[0-9A-HJKMNP-TV-Z]{26}$")
        }

        test("ULID 앞 10자는 밀리초 시각이다. 2026-11-10T03:12:45.123Z 이면 01M71Q3723 이다") {
            generator().next().value.substring(3, 13) shouldBe "01M71Q3723"
        }

        test("시각이 늦으면 문자열로도 뒤에 온다") {
            val earlier = generator(at = now).next().value
            val later = generator(at = now.plusMillis(1)).next().value

            earlier shouldBeLessThan later
        }

        test("같은 시계와 같은 seed 면 같은 txnId 가 나온다") {
            generator().next() shouldBe generator().next()
        }

        test("같은 밀리초 안에서도 연달아 만든 txnId 는 서로 다르다") {
            val gen = generator()

            gen.next() shouldNotBe gen.next()
        }
    })
