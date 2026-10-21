package com.gijun.fds.fakepg

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.fakepg.exception.ErrorResponse
import com.gijun.fds.fakepg.exception.FakePgException
import com.gijun.fds.fakepg.payment.web.paymentRoutes
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.http.ContentType
import io.ktor.serialization.jackson3.JacksonConverter
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.netty.EngineMain
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.routing.routing

private val log = KotlinLogging.logger {}

fun main(args: Array<String>) {
    EngineMain.main(args)
}

/** application.conf 가 부르는 진입 모듈. */
fun Application.module() {
    install(CallLogging) {
        mdc("idempotencyKey") { call -> call.request.headers["Idempotency-Key"] }
    }
    install(StatusPages) {
        exception<FakePgException> { call, cause ->
            call.respond(cause.status, ErrorResponse(cause.code, cause.message))
        }
    }
    install(ContentNegotiation) {
        register(ContentType.Application.Json, JacksonConverter(ContractJson.mapper))
    }
    routing {
        paymentRoutes()
    }

    log.info { "fake-pg 기동" }
}
