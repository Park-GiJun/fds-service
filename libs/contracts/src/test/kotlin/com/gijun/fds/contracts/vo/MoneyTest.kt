package com.gijun.fds.contracts.vo

import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll

class MoneyTest :
    FunSpec({
        test("0 이상의 원 단위 금액은 만들 수 있다") {
            checkAll(Arb.long(min = 0L)) { amount ->
                Money.krw(amount).amount shouldBe amount
            }
        }

        test("음수 금액은 만들 수 없다") {
            checkAll(Arb.long(max = -1L)) { amount ->
                shouldThrow<IllegalArgumentException> { Money.krw(amount) }
            }
        }

        test("통화 코드는 세 글자 대문자여야 한다") {
            shouldThrow<IllegalArgumentException> { Money(1_000, "krw") }
            shouldThrow<IllegalArgumentException> { Money(1_000, "WON1") }
        }
    })
