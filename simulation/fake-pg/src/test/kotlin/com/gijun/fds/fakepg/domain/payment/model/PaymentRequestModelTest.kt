package com.gijun.fds.fakepg.domain.payment.model

import com.gijun.fds.contracts.vo.Money
import com.gijun.fds.fakepg.shared.domain.exception.InvalidPaymentRequestException
import io.kotest.assertions.throwables.shouldNotThrowAny
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec

class PaymentRequestModelTest :
    FunSpec({
        test("금액이 0 이면 결제 요청을 만들 수 없다. contracts Money 는 0 을 허용하므로 여기서 막는다") {
            shouldThrow<InvalidPaymentRequestException> {
                PaymentFixtures.request(money = Money.krw(0))
            }
        }

        test("금액이 1 원 이상이면 만들 수 있다") {
            shouldNotThrowAny {
                PaymentFixtures.request(money = Money.krw(1))
            }
        }
    })
