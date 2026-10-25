package com.gijun.fds.fakepg.domain.payment

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.contracts.vo.UserId
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.APPROVED_AT
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.TXN_ID
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.authorized
import com.gijun.fds.fakepg.domain.payment.PaymentModelFixtures.payment
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class PaymentModelTest :
    FunSpec({
        test("금액이 0 이면 만들 수 없다") {
            shouldThrow<IllegalArgumentException> { payment.copy(money = Money.krw(0)) }
        }

        test("userId · 금액 · 통화가 같으면 같은 결제의 기록이다") {
            payment.isSamePaymentAs(authorized) shouldBe true
        }

        test("원장에 없는 필드(가맹점 등)가 달라도 같은 결제로 본다") {
            payment.copy(merchantId = "m_other", mcc = "0000").isSamePaymentAs(authorized) shouldBe true
        }

        test("userId · 금액 · 통화 중 하나라도 다르면 다른 결제다") {
            payment.copy(userId = UserId("u_other")).isSamePaymentAs(authorized) shouldBe false
            payment.copy(money = Money.krw(35_001)).isSamePaymentAs(authorized) shouldBe false
            payment.copy(money = Money(35_000, "USD")).isSamePaymentAs(authorized) shouldBe false
        }

        test("승인 이벤트는 요청 필드와 원장의 txnId · approvedAt 으로 만든다") {
            val event = payment.toAuthorizedEvent(TXN_ID, APPROVED_AT)

            event.txnId shouldBe TXN_ID
            event.approvedAt shouldBe APPROVED_AT
            event.userId shouldBe payment.userId
            event.money() shouldBe payment.money
            event.merchantId shouldBe payment.merchantId
            event.cardMasked shouldBe payment.cardMasked
        }
    })
