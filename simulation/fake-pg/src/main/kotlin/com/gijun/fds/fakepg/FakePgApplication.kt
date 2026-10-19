package com.gijun.fds.fakepg

import io.ktor.server.application.Application
import io.ktor.server.netty.EngineMain

fun main(args: Array<String>) {
    EngineMain.main(args)
}

/** application.conf 가 부르는 진입 모듈. */
fun Application.module() {
    // TODO: 결제 승인 API — SIM001 §6
}
