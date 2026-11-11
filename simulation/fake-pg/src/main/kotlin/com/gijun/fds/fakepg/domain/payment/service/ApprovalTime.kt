package com.gijun.fds.fakepg.domain.payment.service

import com.gijun.fds.fakepg.shared.domain.exception.InvalidPaymentRequestException
import java.time.Instant
import java.time.temporal.ChronoUnit

object ApprovalTime {
    fun resolve(
        simulatedApprovedAt: Instant?,
        now: Instant,
    ): Instant {
        if (simulatedApprovedAt != null && simulatedApprovedAt.isAfter(now)) {
            throw InvalidPaymentRequestException("simulatedApprovedAt 이 현재 시각보다 미래다: $simulatedApprovedAt")
        }
        return (simulatedApprovedAt ?: now).truncatedTo(ChronoUnit.MICROS)
    }
}
