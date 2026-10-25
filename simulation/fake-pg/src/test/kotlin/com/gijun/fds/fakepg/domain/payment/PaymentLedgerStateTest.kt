package com.gijun.fds.fakepg.domain.payment

import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.authorized
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.declined
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.published
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe

class PaymentLedgerStateTest :
    FunSpec({
        test("기록이 없으면 New") {
            PaymentLedgerState.of(emptyList()) shouldBe PaymentLedgerState.New
        }

        test("AUTHORIZED 만 있으면 Authorized (발행 중 실패)") {
            PaymentLedgerState.of(listOf(authorized)) shouldBe PaymentLedgerState.Authorized(authorized)
        }

        test("PUBLISHED 가 있으면 순서와 상관없이 Published") {
            PaymentLedgerState.of(listOf(authorized, published)) shouldBe PaymentLedgerState.Published(published)
            PaymentLedgerState.of(listOf(published, authorized)) shouldBe PaymentLedgerState.Published(published)
        }

        test("DECLINED 가 있으면 Declined") {
            PaymentLedgerState.of(listOf(declined)) shouldBe PaymentLedgerState.Declined(declined)
        }
    })
