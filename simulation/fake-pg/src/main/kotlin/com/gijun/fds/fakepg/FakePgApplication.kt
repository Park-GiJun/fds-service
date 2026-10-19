package com.gijun.fds.fakepg

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.fakepg.config.FakePgSettings
import com.gijun.fds.fakepg.fault.FaultInjector
import com.gijun.fds.fakepg.fault.faultRoutes
import com.gijun.fds.fakepg.id.EventIdGenerator
import com.gijun.fds.fakepg.id.TxnIdGenerator
import com.gijun.fds.fakepg.kafka.AuthorizedEventPublisher
import com.gijun.fds.fakepg.ledger.FakePgDatabase
import com.gijun.fds.fakepg.ledger.PaymentLedger
import com.gijun.fds.fakepg.payment.PaymentAuthorization
import com.gijun.fds.fakepg.payment.paymentRoutes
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
import kotlin.random.Random
import kotlinx.coroutines.CoroutineName
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.Producer
import org.apache.kafka.common.serialization.StringSerializer

private val log = KotlinLogging.logger {}

fun main(args: Array<String>) {
    EngineMain.main(args)
}

/** application.conf 가 부르는 진입 모듈. 설정을 읽어 실제 DB·Kafka 를 붙인다. */
suspend fun Application.module() {
    val settings = FakePgSettings.from(environment.config)
    val database = FakePgDatabase.connect(settings.db)
    val producer = KafkaProducer(settings.kafka.toProperties(), StringSerializer(), StringSerializer())

    fakePgModule(
        database = database,
        producer = producer,
        clock = Clock.systemUTC(),
        faults = FaultInjector(Random.Default),
    )
    // fakePgModule 이 늦은 발행을 먼저 취소한 뒤에 닫는다 (구독 순서대로 불린다).
    monitor.subscribe(ApplicationStopped) {
        producer.close()
        database.close()
    }
    log.info { "fake-pg 기동 port=${settings.port}" }
}

/**
 * 라우트와 플러그인. 테스트는 이 함수에 embedded-postgres · MockProducer · 고정 시계를 넣어 띄운다.
 * DB 와 producer 는 호출한 쪽이 닫는다.
 */
fun Application.fakePgModule(
    database: FakePgDatabase,
    producer: Producer<String, String>,
    clock: Clock,
    faults: FaultInjector,
) {
    // 순서 뒤바뀜 장애의 늦은 발행이 도는 곳. 앱이 멈추면 취소한다 — 남은 결제는 AUTHORIZED 만 남는다 (SIM001 §6.2).
    val backgroundScope = CoroutineScope(SupervisorJob() + Dispatchers.IO + CoroutineName("fake-pg-reorder"))
    monitor.subscribe(ApplicationStopped) {
        val pending = backgroundScope.coroutineContext[Job]?.children?.count() ?: 0
        if (pending > 0) log.warn { "종료하면서 늦은 발행을 취소한다 pending=$pending" }
        backgroundScope.cancel("fake-pg 종료")
    }

    val authorization =
        PaymentAuthorization(
            ledger = PaymentLedger(database, clock),
            publisher = AuthorizedEventPublisher(producer, EventIdGenerator(clock)),
            txnIds = TxnIdGenerator(clock),
            faults = faults,
            clock = clock,
            backgroundScope = backgroundScope,
        )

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
        paymentRoutes(authorization, faults)
        faultRoutes(faults)
    }
}

data class ErrorResponse(
    val code: String,
    val message: String,
)
