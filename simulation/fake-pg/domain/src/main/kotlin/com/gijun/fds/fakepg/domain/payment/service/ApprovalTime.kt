package com.gijun.fds.fakepg.domain.payment.service

import java.time.Instant
import java.time.temporal.ChronoUnit

object ApprovalTime {
    fun resolve(
        simulatedApprovedAt: Instant?,
        now: Instant,
    ): Instant {
        require(simulatedApprovedAt == null || !simulatedApprovedAt.isAfter(now)) {
            "simulatedApprovedAt must not be in the future: $simulatedApprovedAt"
        }
        return (simulatedApprovedAt ?: now).truncatedTo(ChronoUnit.MICROS)
    }
}
