package com.gijun.fds.trafficbot.shared.domain.exception

import com.gijun.fds.kernel.exception.ErrorCode

enum class TrafficBotErrorCode : ErrorCode {
    FAKE_PG_UNAVAILABLE,
    ;

    override val code: String get() = name
}
