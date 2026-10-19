package com.gijun.fds.trafficbot.persona

import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.longs.shouldBeGreaterThanOrEqual
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.double
import io.kotest.property.checkAll

class KrwAmountsTest :
    FunSpec({
        test("금액은 100원 단위로 반올림한다") {
            KrwAmounts.roundToHundred(12_349.0) shouldBe 12_300
            KrwAmounts.roundToHundred(12_350.0) shouldBe 12_400
        }

        test("금액은 최소 100원이다") {
            KrwAmounts.roundToHundred(0.3) shouldBe 100
            KrwAmounts.roundToHundred(49.0) shouldBe 100
        }

        test("어떤 양수 금액도 100원 단위이고 100원 이상이다") {
            checkAll(Arb.double(0.0..1.0e9, includeNaNs = false)) { raw ->
                val amount = KrwAmounts.roundToHundred(raw)
                amount % 100 shouldBe 0
                amount shouldBeGreaterThanOrEqual 100
            }
        }
    })
