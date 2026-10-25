package com.gijun.fds.fakepg

import com.gijun.fds.contracts.ContractJson
import com.gijun.fds.fakepg.domain.payment.ServerFailurePolicy
import com.gijun.fds.fakepg.domain.payment.TxnIdGenerator
import com.gijun.fds.fakepg.exception.ErrorResponse
import com.gijun.fds.fakepg.exception.FakePgException
import com.gijun.fds.fakepg.infrastructure.kafka.FakePgKafka
import com.gijun.fds.fakepg.infrastructure.kafka.KafkaPaymentEventPublisher
import com.gijun.fds.fakepg.infrastructure.persistence.FakePgDatabase
import com.gijun.fds.fakepg.infrastructure.persistence.payment.PaymentLedgerRepository
import com.gijun.fds.fakepg.service.payment.PaymentService
import com.gijun.fds.fakepg.web.payment.paymentRoutes
import io.github.oshai.kotlinlogging.KotlinLogging
import io.ktor.http.ContentType
import io.ktor.serialization.jackson3.JacksonConverter
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopped
import io.ktor.server.application.install
import io.ktor.server.netty.EngineMain
import io.ktor.server.plugins.calllogging.CallLogging
import io.ktor.server.plugins.contentnegotiation.ContentNegotiation
import io.ktor.server.plugins.statuspages.StatusPages
import io.ktor.server.response.respond
import io.ktor.server.routing.routing
import java.time.Clock
import java.time.Duration
import kotlin.random.Random
import org.apache.kafka.clients.producer.Producer

private val log = KotlinLogging.logger {}

private val PRODUCER_CLOSE_TIMEOUT: Duration = Duration.ofSeconds(5)

fun main(args: Array<String>) {
    EngineMain.main(args)
}

fun Application.module() {
    fakePg(connectProducer = { FakePgKafka.connect(kafkaSettings()) })
}

fun Application.fakePg(connectProducer: () -> Producer<String, String>) {
    val database = FakePgDatabase.connect(dbSettings())
    val producer =
        runCatching(connectProducer)
            .onFailure { database.close() }
            .getOrThrow()
    monitor.subscribe(ApplicationStopped) {
        producer.close(PRODUCER_CLOSE_TIMEOUT)
        database.close()
    }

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
    val clock = Clock.systemUTC()
    val paymentService =
        PaymentService(
            database = database,
            ledger = PaymentLedgerRepository(),
            publisher = KafkaPaymentEventPublisher(producer),
            txnIds = TxnIdGenerator(clock, Random.Default),
            clock = clock,
            serverFailure = ServerFailurePolicy(failureRate(), Random.Default),
        )
    routing {
        paymentRoutes(paymentService)
    }

    log.info { "fake-pg 기동" }
}

private fun Application.dbSettings(): FakePgDatabase.Settings {
    val db = environment.config.config("fake-pg.db")
    return FakePgDatabase.Settings(
        url = db.property("url").getString(),
        username = db.property("username").getString(),
        password = db.property("password").getString(),
        poolSize = db.property("pool-size").getString().toInt(),
    )
}

private fun Application.kafkaSettings(): FakePgKafka.Settings {
    val kafka = environment.config.config("fake-pg.kafka")
    return FakePgKafka.Settings(
        bootstrapServers = kafka.property("bootstrap-servers").getString(),
        acks = kafka.property("acks").getString(),
        enableIdempotence = kafka.property("enable-idempotence").getString().toBooleanStrict(),
        lingerMs = kafka.property("linger-ms").getString().toInt(),
        requestTimeoutMs = kafka.property("request-timeout-ms").getString().toInt(),
        deliveryTimeoutMs = kafka.property("delivery-timeout-ms").getString().toInt(),
        maxBlockMs = kafka.property("max-block-ms").getString().toInt(),
    )
}

private fun Application.failureRate(): Double =
    environment.config
        .property("fake-pg.failure-rate")
        .getString()
        .toDouble()
