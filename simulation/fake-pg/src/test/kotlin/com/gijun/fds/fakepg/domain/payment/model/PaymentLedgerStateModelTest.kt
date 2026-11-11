package com.gijun.fds.fakepg.domain.payment.model

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.fakepg.domain.payment.enums.PaymentLedgerEntryType
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.datatest.withData
import io.kotest.matchers.shouldBe

class PaymentLedgerStateModelTest :
    FunSpec({
        fun stateOf(vararg entries: PaymentLedgerEntryModel) = PaymentLedgerStateModel.of(entries.toList())

        test("기록이 없으면 새로 승인한다") {
            stateOf().decide(PaymentFixtures.request()) shouldBe PaymentLedgerDecision.NewAuthorization
        }

        test("PUBLISHED 가 있으면 원장의 txnId 와 approvedAt 을 그대로 돌려주고 다시 발행하지 않는다") {
            stateOf(PaymentFixtures.authorized(), PaymentFixtures.published()).decide(PaymentFixtures.request()) shouldBe
                PaymentLedgerDecision.AlreadyPublished(PaymentFixtures.TXN_ID, PaymentFixtures.APPROVED_AT)
        }

        test("AUTHORIZED 만 있으면 그 기록의 txnId 와 approvedAt 으로 다시 발행한다") {
            stateOf(PaymentFixtures.authorized()).decide(PaymentFixtures.request()) shouldBe
                PaymentLedgerDecision.RetryPublish(PaymentFixtures.TXN_ID, PaymentFixtures.APPROVED_AT)
        }

        test("기록 순서가 섞여 있어도 판정은 같다") {
            stateOf(PaymentFixtures.published(), PaymentFixtures.authorized()).decide(PaymentFixtures.request()) shouldBe
                PaymentLedgerDecision.AlreadyPublished(PaymentFixtures.TXN_ID, PaymentFixtures.APPROVED_AT)
        }

        context("같은 키인데 userId · 금액 · 통화 중 하나라도 원장과 다르면 키 불일치다") {
            withData(
                nameFn = { it.first },
                "userId" to PaymentFixtures.request(userId = UserId("u_smoke_000002")),
                "금액" to PaymentFixtures.request(money = Money.krw(25_100)),
                "통화" to PaymentFixtures.request(money = Money(25_000, "USD")),
            ) { (_, request) ->
                stateOf(PaymentFixtures.authorized()).decide(request) shouldBe PaymentLedgerDecision.KeyMismatch
                stateOf(PaymentFixtures.authorized(), PaymentFixtures.published()).decide(request) shouldBe
                    PaymentLedgerDecision.KeyMismatch
            }
        }

        test("원장에 없는 값(simulatedApprovedAt)만 다르면 키 불일치가 아니다") {
            val request = PaymentFixtures.request(simulatedApprovedAt = PaymentFixtures.APPROVED_AT.minusSeconds(60))

            stateOf(PaymentFixtures.authorized(), PaymentFixtures.published()).decide(request) shouldBe
                PaymentLedgerDecision.AlreadyPublished(PaymentFixtures.TXN_ID, PaymentFixtures.APPROVED_AT)
        }

        test("PUBLISHED 만 있고 AUTHORIZED 가 없으면 오류다") {
            shouldThrow<IllegalStateException> {
                stateOf(PaymentFixtures.published())
            }
        }

        test("다른 키의 기록이 섞여 있으면 상태를 만들 수 없다") {
            val other =
                PaymentFixtures.entry(PaymentLedgerEntryType.AUTHORIZED, idempotencyKey = PaymentFixtures.OTHER_IDEMPOTENCY_KEY)

            shouldThrow<IllegalArgumentException> {
                stateOf(PaymentFixtures.authorized(), other)
            }
        }
    })
