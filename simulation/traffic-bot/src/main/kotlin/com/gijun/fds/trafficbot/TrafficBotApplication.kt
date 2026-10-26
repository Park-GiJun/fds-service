package com.gijun.fds.trafficbot

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.trafficbot.infrastructure.client.fakepg.FakePgClient
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import io.ktor.http.ContentType
import io.ktor.serialization.jackson3.JacksonConverter
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.netty.EngineMain
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation

private val log = KotlinLogging.logger {}

fun main(args: Array<String>) {
    EngineMain.main(args)
}

fun Application.module() {
    trafficBot(fakePgEngine = CIO.create())
}

fun Application.trafficBot(fakePgEngine: HttpClientEngine) {
    val fakePg = FakePgClient(fakePgEngine, fakePgSettings())
    monitor.subscribe(ApplicationStopped) {
        fakePg.close()
        fakePgEngine.close()
    }

    install(CallLogging)
    install(ContentNegotiation) {
        register(ContentType.Application.Json, JacksonConverter(ContractJson.mapper))
    }

    log.info { "traffic-bot 기동" }
}

private fun Application.fakePgSettings(): FakePgClient.Settings {
    val fakePg = environment.config.config("sim.fake-pg")
    return FakePgClient.Settings(
        baseUrl = fakePg.property("base-url").getString(),
        requestTimeoutMs = fakePg.property("request-timeout-ms").getString().toLong(),
    )
}
