package com.gijun.fds.trafficbot.infrastructure.adapter.inbound.discord

import com.gijun.fds.trafficbot.application.dto.command.CarryMessageCommand
import com.gijun.fds.trafficbot.application.dto.result.CarryMessageResult
import com.gijun.fds.trafficbot.application.handler.CarryCommandHandler
import com.gijun.fds.trafficbot.application.port.inbound.CarryMessageUseCase
import com.gijun.fds.trafficbot.infrastructure.adapter.outbound.client.fakepg.EchoQueryClientAdapter
import com.gijun.fds.trafficbot.shared.infrastructure.config.ClockConfig
import com.gijun.fds.trafficbot.shared.infrastructure.config.FakePgClientConfig
import com.gijun.fds.trafficbot.shared.infrastructure.config.FakePgProperties
import com.sun.net.httpserver.HttpServer
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.collections.shouldHaveSize
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe
import io.kotest.matchers.string.shouldStartWith
import io.micrometer.observation.ObservationRegistry
import java.net.InetSocketAddress
import java.time.Instant
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.slf4j.MDC
import org.springframework.boot.SpringBootConfiguration
import org.springframework.boot.WebApplicationType
import org.springframework.boot.autoconfigure.EnableAutoConfiguration
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.boot.context.properties.EnableConfigurationProperties
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.context.annotation.Import

@SpringBootConfiguration
@EnableAutoConfiguration
@EnableConfigurationProperties(FakePgProperties::class)
@Import(
    ClockConfig::class,
    FakePgClientConfig::class,
    EchoQueryClientAdapter::class,
    CarryCommandHandler::class,
    CarryDiscordAdapter::class,
)
class CarryTestApplication

class CarryDiscordAdapterTracingTest :
    FunSpec({
        val receivedTraceparents = CopyOnWriteArrayList<String>()
        lateinit var fakePg: HttpServer
        lateinit var context: ConfigurableApplicationContext

        beforeSpec {
            fakePg = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
            fakePg.createContext("/v1/echo") { exchange ->
                val traceparent = exchange.requestHeaders.getFirst("traceparent").orEmpty()
                receivedTraceparents += traceparent
                val traceId = traceparent.split("-").getOrNull(1)
                val body =
                    """{"data":{"message":"안녕","fakePgReceivedAt":"2026-11-07T03:12:45.140Z","traceId":"$traceId"}}"""
                        .toByteArray()
                exchange.responseHeaders.add("Content-Type", "application/json")
                exchange.sendResponseHeaders(200, body.size.toLong())
                exchange.responseBody.use { it.write(body) }
            }
            fakePg.start()

            context =
                SpringApplicationBuilder(CarryTestApplication::class.java)
                    .web(WebApplicationType.NONE)
                    .properties(
                        "OTLP_TRACING_ENDPOINT=http://127.0.0.1:9/v1/traces",
                        "FAKEPG_BASE_URL=http://127.0.0.1:${fakePg.address.port}",
                        "DISCORD_BOT_TOKEN=unused",
                        "DISCORD_GUILD_ID=0",
                    ).run()
        }

        afterSpec {
            context.close()
            fakePg.stop(0)
        }

        test("Discord 입구에서 연 trace 가 traceparent 로 fake-pg 까지 이어지고 두 traceId 가 같다") {
            val reply = context.getBean(CarryDiscordAdapter::class.java).carry("안녕")

            receivedTraceparents shouldHaveSize 1
            val sentTraceId = receivedTraceparents.single().split("-")[1]
            val lines = reply.lines()
            lines[0] shouldBe "안녕"
            lines[1] shouldStartWith "traffic-bot : "
            lines[2] shouldBe "fake-pg : 2026-11-07T03:12:45.140Z traceId=$sentTraceId"
            val trafficBotTraceId = lines[1].substringAfter("traceId=")
            trafficBotTraceId shouldNotBe "-"
            trafficBotTraceId shouldBe sentTraceId
        }

        test("fake-pg 호출이 실패하면 멈추지 않고 실패 메시지로 답한다") {
            val failing =
                object : CarryMessageUseCase {
                    override suspend fun carryMessage(command: CarryMessageCommand): CarryMessageResult =
                        throw IllegalStateException("연결 거부")
                }

            val reply = CarryDiscordAdapter(failing, ObservationRegistry.NOOP).carry("안녕")

            reply shouldStartWith "fake-pg 까지 가지 못했다: IllegalStateException"
        }

        test("Discord 입구에서 연 trace 의 traceId 가 스레드가 바뀌어도 로그 MDC 에 남아 있다") {
            val seen = mutableMapOf<String, String?>()
            val probe =
                object : CarryMessageUseCase {
                    override suspend fun carryMessage(command: CarryMessageCommand): CarryMessageResult {
                        seen["before"] = MDC.get("traceId")
                        delay(20)
                        seen["afterDelay"] = MDC.get("traceId")
                        seen["onOtherDispatcher"] = withContext(Dispatchers.IO) { MDC.get("traceId") }
                        return CarryMessageResult("안녕", Instant.EPOCH, Instant.EPOCH, null)
                    }
                }
            val registry = context.getBean(ObservationRegistry::class.java)

            val reply = withContext(Dispatchers.Default) { CarryDiscordAdapter(probe, registry).carry("안녕") }

            val trafficBotTraceId = reply.lines()[1].substringAfter("traceId=")
            trafficBotTraceId shouldNotBe "-"
            seen shouldBe mapOf("before" to trafficBotTraceId, "afterDelay" to trafficBotTraceId, "onOtherDispatcher" to trafficBotTraceId)
            MDC.get("traceId") shouldBe null
        }
    })
