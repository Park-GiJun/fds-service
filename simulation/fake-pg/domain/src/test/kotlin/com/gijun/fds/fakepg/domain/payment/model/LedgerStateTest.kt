package com.gijun.fds.fakepg.domain.payment.model

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.fakepg.domain.payment.enums.EntryType
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withData
import io.kotest.matchers.shouldBe

class LedgerStateTest :
    FunSpec({
        test("기록이 없으면 새로 승인한다") {
            LedgerState(emptyList()).decide(PaymentFixtures.request()) shouldBe LedgerDecision.NewAuthorization
        }

        test("PUBLISHED 가 있으면 원장의 txnId 와 approvedAt 을 그대로 돌려주고 다시 발행하지 않는다") {
            val state = LedgerState(listOf(PaymentFixtures.authorized(), PaymentFixtures.published()))

            state.decide(PaymentFixtures.request()) shouldBe
                LedgerDecision.AlreadyPublished(PaymentFixtures.TXN_ID, PaymentFixtures.APPROVED_AT)
        }

        test("AUTHORIZED 만 있으면 그 기록의 txnId 와 approvedAt 으로 다시 발행한다") {
            val state = LedgerState(listOf(PaymentFixtures.authorized()))

            state.decide(PaymentFixtures.request()) shouldBe
                LedgerDecision.RetryPublish(PaymentFixtures.TXN_ID, PaymentFixtures.APPROVED_AT)
        }

        test("기록 순서가 섞여 있어도 판정은 같다") {
            val state = LedgerState(listOf(PaymentFixtures.published(), PaymentFixtures.authorized()))

            state.decide(PaymentFixtures.request()) shouldBe
                LedgerDecision.AlreadyPublished(PaymentFixtures.TXN_ID, PaymentFixtures.APPROVED_AT)
        }

        context("같은 키인데 userId · 금액 · 통화 중 하나라도 원장과 다르면 키 불일치다") {
            withData(
                nameFn = { it.first },
                "userId" to PaymentFixtures.request(userId = UserId("u_smoke_000002")),
                "금액" to PaymentFixtures.request(money = Money.krw(25_100)),
                "통화" to PaymentFixtures.request(money = Money(25_000, "USD")),
            ) { (_, request) ->
                LedgerState(listOf(PaymentFixtures.authorized())).decide(request) shouldBe
                    LedgerDecision.KeyMismatch
                LedgerState(listOf(PaymentFixtures.authorized(), PaymentFixtures.published())).decide(request) shouldBe
                    LedgerDecision.KeyMismatch
            }
        }

        test("원장에 없는 값(simulatedApprovedAt)만 다르면 키 불일치가 아니다") {
            val state = LedgerState(listOf(PaymentFixtures.authorized(), PaymentFixtures.published()))
            val request = PaymentFixtures.request(simulatedApprovedAt = PaymentFixtures.APPROVED_AT.minusSeconds(60))

            state.decide(request) shouldBe
                LedgerDecision.AlreadyPublished(PaymentFixtures.TXN_ID, PaymentFixtures.APPROVED_AT)
        }

        test("DECLINED 기록을 만나면 오류다. fake-pg 는 거절하지 않는다") {
            val declined = PaymentFixtures.entry(EntryType.DECLINED, txnId = null, approvedAt = null)

            shouldThrow<IllegalStateException> {
                LedgerState(listOf(declined)).decide(PaymentFixtures.request())
            }
        }

        test("PUBLISHED 만 있고 AUTHORIZED 가 없으면 오류다") {
            shouldThrow<IllegalStateException> {
                LedgerState(listOf(PaymentFixtures.published())).decide(PaymentFixtures.request())
            }
        }

        test("다른 키의 기록이 섞여 있으면 상태를 만들 수 없다") {
            val other = PaymentFixtures.entry(EntryType.AUTHORIZED, idempotencyKey = PaymentFixtures.OTHER_IDEMPOTENCY_KEY)

            shouldThrow<IllegalArgumentException> {
                LedgerState(listOf(PaymentFixtures.authorized(), other))
            }
        }
    })
