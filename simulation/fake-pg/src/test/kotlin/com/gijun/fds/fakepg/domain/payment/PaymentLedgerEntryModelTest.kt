package com.gijun.fds.fakepg.domain.payment

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.APPROVED_AT
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.TXN_ID
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.authorized
import com.gijun.fds.fakepg.domain.payment.PaymentLedgerEntryModelFixtures.declined
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.property.Arb
import io.kotest.property.arbitrary.enum
import io.kotest.property.arbitrary.filter
import io.kotest.property.arbitrary.long
import io.kotest.property.checkAll

// 모델 불변식은 DB 제약(chk_payment_ledger_amount_positive · chk_payment_ledger_txn_id)과 같은 규칙이다. approvedAt 규칙은 모델에만 있다.
class PaymentLedgerEntryModelTest :
    FunSpec({
        val decided = Arb.enum<PaymentLedgerEntryType>().filter { it != PaymentLedgerEntryType.DECLINED }

        test("AUTHORIZED · PUBLISHED 는 txnId 와 approvedAt 이 있고 금액이 양수면 만들 수 있다") {
            checkAll(decided, Arb.long(min = 1L)) { type, amount ->
                val entry = authorized.copy(entryType = type, money = Money.krw(amount))

                entry.entryType shouldBe type
                entry.money.amount shouldBe amount
            }
        }

        test("DECLINED 는 txnId 와 approvedAt 없이 만들 수 있다") {
            declined.txnId shouldBe null
            declined.approvedAt shouldBe null
        }

        test("금액이 0 이면 어떤 기록도 만들 수 없다") {
            // Money 는 0 원을 허용하지만 원장은 받지 않는다.
            checkAll(Arb.enum<PaymentLedgerEntryType>()) { type ->
                val base = if (type == PaymentLedgerEntryType.DECLINED) declined else authorized.copy(entryType = type)
                shouldThrow<IllegalArgumentException> { base.copy(money = Money.krw(0)) }
            }
        }

        test("AUTHORIZED · PUBLISHED 에 txnId 가 없으면 만들 수 없다") {
            checkAll(decided) { type ->
                shouldThrow<IllegalArgumentException> { authorized.copy(entryType = type, txnId = null) }
            }
        }

        test("AUTHORIZED · PUBLISHED 에 approvedAt 이 없으면 만들 수 없다") {
            checkAll(decided) { type ->
                shouldThrow<IllegalArgumentException> { authorized.copy(entryType = type, approvedAt = null) }
            }
        }

        test("DECLINED 에 txnId 가 있으면 만들 수 없다") {
            shouldThrow<IllegalArgumentException> { declined.copy(txnId = TXN_ID) }
        }

        test("DECLINED 에 approvedAt 이 있으면 만들 수 없다") {
            shouldThrow<IllegalArgumentException> { declined.copy(approvedAt = APPROVED_AT) }
        }
    })
