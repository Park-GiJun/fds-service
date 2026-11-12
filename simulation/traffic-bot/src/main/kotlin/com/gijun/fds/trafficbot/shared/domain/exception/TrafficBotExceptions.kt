package com.gijun.fds.trafficbot.shared.domain.exception

import com.gijun.fds.kernel.exception.UnavailableException

class FakePgUnavailableException(
    reason: String,
    cause: Throwable? = null,
) : UnavailableException(
        errorCode = TrafficBotErrorCode.FAKE_PG_UNAVAILABLE,
        message = "fake-pg 에 닿지 못했습니다: $reason",
        cause = cause,
    )
