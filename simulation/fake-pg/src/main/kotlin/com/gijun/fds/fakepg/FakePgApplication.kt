package com.gijun.fds.fakepg

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.fakepg.config.FakePgSettings
import com.gijun.fds.fakepg.id.EventIdGenerator
import com.gijun.fds.fakepg.id.TxnIdGenerator
import com.gijun.fds.fakepg.kafka.AuthorizedEventPublisher
import com.gijun.fds.fakepg.payment.PaymentAuthorization
import com.gijun.fds.fakepg.payment.paymentRoutes
import com.gijun.fds.fakepg.persistence.FakePgDatabase
import com.gijun.fds.fakepg.persistence.PaymentStore
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.jackson3.JacksonConverter
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.netty.EngineMain
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.routing.routing
import java.time.Clock
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.common.serialization.StringSerializer

private val log = KotlinLogging.logger {}

fun main(args: Array<String>) {
    EngineMain.main(args)
}

/** application.conf 가 부르는 진입 모듈. 설정을 읽어 실제 DB·Kafka 를 붙인다. */
suspend fun Application.module() {
    val settings = FakePgSettings.from(environment.config)
    val database = FakePgDatabase.connect(settings.db)
    val producer =
        KafkaProducer(
            settings.kafka.toProperties(),
            StringSerializer(),
            StringSerializer(),
        )
    monitor.subscribe(ApplicationStopped) {
        producer.close()
        database.close()
    }

    fakePgModule(
        authorization =
            PaymentAuthorization(
                store = PaymentStore(database),
                publisher = AuthorizedEventPublisher(producer, EventIdGenerator(Clock.systemUTC())),
                txnIds = TxnIdGenerator(Clock.systemUTC()),
                clock = Clock.systemUTC(),
            ),
    )
    log.info { "fake-pg 기동 port=${settings.port}" }
}

/** 라우트와 플러그인. 테스트는 이 함수에 가짜 의존성을 넣어 띄운다. */
fun Application.fakePgModule(authorization: PaymentAuthorization) {
    install(ContentNegotiation) {
        // 계약과 같은 직렬화 규칙을 쓴다 (ADR-0007, ContractJson).
        register(ContentType.Application.Json, JacksonConverter(ContractJson.mapper))
    }
    install(StatusPages) {
        exception<FakePgException> { call, cause ->
            call.respond(cause.status, ErrorResponse(cause.code, cause.message))
        }
        exception<Throwable> { call, cause ->
            log.error(cause) { "처리하지 못한 예외" }
            call.respond(HttpStatusCode.InternalServerError, ErrorResponse("INTERNAL_ERROR", "내부 오류"))
        }
    }
    routing {
        paymentRoutes(authorization)
    }
}

data class ErrorResponse(
    val code: String,
    val message: String,
)
