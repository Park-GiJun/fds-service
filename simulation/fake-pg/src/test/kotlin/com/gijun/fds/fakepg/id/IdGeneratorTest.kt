package com.gijun.fds.fakepg.id

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

class IdGeneratorTest :
    FunSpec({
        val clock = Clock.fixed(Instant.parse("2026-10-18T03:00:00Z"), ZoneOffset.UTC)

        test("txnId 는 pg_ 접두어 + Crockford base32 ULID 26자다") {
            TxnIdGenerator(clock).next().value shouldMatch Regex("^pg_[0-9A-HJKMNP-TV-Z]{26}$")
        }

        test("txnId 의 앞 10자는 시각이라 같은 ms 안에서는 같고 시간순으로 정렬된다") {
            val earlier = TxnIdGenerator(clock).next().value
            val later = TxnIdGenerator(Clock.offset(clock, java.time.Duration.ofMillis(1))).next().value

            earlier.substring(3, 13) shouldBe TxnIdGenerator(clock).next().value.substring(3, 13)
            (earlier < later) shouldBe true
        }

        test("eventId 는 시각이 앞에 들어간 UUID 버전 7 이다") {
            val uuid = UUID.fromString(EventIdGenerator(clock).next())

            uuid.version() shouldBe 7
            uuid.variant() shouldBe 2
            (uuid.mostSignificantBits ushr 16) shouldBe clock.millis()
        }
    })
