package com.gijun.fds.trafficbot

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.trafficbot.config.TrafficBotSettings
import com.gijun.fds.trafficbot.id.EventIdGenerator
import com.gijun.fds.trafficbot.kafka.KafkaSimulationEventPublisher
import com.gijun.fds.trafficbot.payment.KtorFakePgClient
import com.gijun.fds.trafficbot.run.RunRegistry
import com.gijun.fds.trafficbot.web.ErrorResponse
import com.gijun.fds.trafficbot.web.runRoutes
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.client.engine.cio.CIO
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.jackson3.JacksonConverter
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.netty.EngineMain
import io.ktor.server.plugins.BadRequestException
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.routing.routing
import java.time.Clock
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.apache.kafka.clients.producer.KafkaProducer

private val log = KotlinLogging.logger {}

fun main(args: Array<String>) {
    EngineMain.main(args)
}

/** application.conf 가 부르는 진입 모듈. 설정을 읽어 실제 fake-pg·Kafka 를 붙인다. */
fun Application.module() {
    val settings = TrafficBotSettings.from(environment.config)
    val clock = Clock.systemUTC()
    val producer = KafkaProducer<String, String>(settings.kafka.toProperties())
    val fakePg = KtorFakePgClient(CIO.create(), settings.fakePg)
    // 실행 루프는 요청 수명과 무관하게 돈다. 앱이 멈출 때 함께 취소한다.
    val runScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    monitor.subscribe(ApplicationStopped) {
        runScope.cancel()
        fakePg.close()
        producer.close()
    }

    trafficBotModule(
        RunRegistry(
            settings = settings,
            fakePg = fakePg,
            publisher = KafkaSimulationEventPublisher(producer, EventIdGenerator(clock), clock),
            wallClock = clock,
            scope = runScope,
        ),
    )
    log.info { "traffic-bot 기동 port=${settings.port} concurrency=${settings.concurrency}" }
}

/** 라우트와 플러그인. 테스트는 이 함수에 가짜 의존성을 넣은 registry 로 띄운다. */
fun Application.trafficBotModule(registry: RunRegistry) {
    install(ContentNegotiation) {
        // 계약과 같은 직렬화 규칙을 쓴다 (ADR-0007, ContractJson).
        register(ContentType.Application.Json, JacksonConverter(ContractJson.mapper))
    }
    install(StatusPages) {
        exception<TrafficBotException> { call, cause ->
            call.respond(cause.status, ErrorResponse(cause.code, cause.message))
        }
        exception<BadRequestException> { call, cause ->
            call.respond(HttpStatusCode.BadRequest, ErrorResponse("INVALID_REQUEST", "요청 본문을 읽지 못했다: ${cause.message}"))
        }
        exception<Throwable> { call, cause ->
            log.error(cause) { "처리하지 못한 예외" }
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse("INTERNAL_ERROR", "내부 오류"))
        }
    }
    routing {
        runRoutes(registry)
    }
}
