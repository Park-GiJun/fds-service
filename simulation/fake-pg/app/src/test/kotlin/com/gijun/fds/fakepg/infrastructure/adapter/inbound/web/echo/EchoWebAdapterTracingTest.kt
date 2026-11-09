package com.gijun.fds.fakepg.infrastructure.adapter.inbound.web.echo

import com.gijun.fds.fakepg.FakePgApplication
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.string.shouldMatch
import org.springframework.boot.builder.SpringApplicationBuilder
import org.springframework.context.ConfigurableApplicationContext
import org.springframework.http.MediaType
import org.springframework.test.web.reactive.server.WebTestClient

class EchoWebAdapterTracingTest :
    FunSpec({
        lateinit var context: ConfigurableApplicationContext
        lateinit var client: WebTestClient

        beforeSpec {
            context =
                SpringApplicationBuilder(FakePgApplication::class.java, MdcProbeWebAdapter::class.java)
                    .properties(
                        "server.port=0",
                        "OTLP_TRACING_ENDPOINT=http://127.0.0.1:9/v1/traces",
                        "KAFKA_BOOTSTRAP_SERVERS=127.0.0.1:9",
                        "spring.autoconfigure.exclude=com.gijun.fds.shared.infrastructure.persistence.FdsPersistenceAutoConfiguration",
                        "logging.structured.format.console=logstash",
                    ).run()
            val port = context.environment.getRequiredProperty("local.server.port")
            client = WebTestClient.bindToServer().baseUrl("http://127.0.0.1:$port").build()
        }

        afterSpec { context.close() }

        test("traceparent 로 받은 trace 를 이어 받고 그 traceId 를 응답에 싣는다") {
            val traceId = "4bf92f3577b34da6a3ce929d0e0e4736"

            client
                .post()
                .uri("/v1/echo")
                .header("traceparent", "00-$traceId-00f067aa0ba902b7-01")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""{"message":"안녕"}""")
                .exchange()
                .expectStatus()
                .isOk
                .expectBody()
                .jsonPath("$.data.message")
                .isEqualTo("안녕")
                .jsonPath("$.data.traceId")
                .isEqualTo(traceId)
                .jsonPath("$.data.fakePgReceivedAt")
                .value<String> { it shouldMatch Regex("""\d{4}-\d{2}-\d{2}T.+Z""") }
        }

        test("suspend 핸들러에서 스레드가 바뀌어도 로그 MDC 에 traceId 가 남아 있다") {
            val traceId = "0af7651916cd43dd8448eb211c80319c"

            client
                .get()
                .uri("/test/mdc")
                .header("traceparent", "00-$traceId-b7ad6b7169203331-01")
                .exchange()
                .expectStatus()
                .isOk
                .expectBody()
                .jsonPath("$.before")
                .isEqualTo(traceId)
                .jsonPath("$.afterDelay")
                .isEqualTo(traceId)
                .jsonPath("$.onOtherDispatcher")
                .isEqualTo(traceId)
        }

        test("traceparent 가 없으면 새 trace 를 시작해 32자 traceId 를 싣는다") {
            client
                .post()
                .uri("/v1/echo")
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue("""{"message":"안녕"}""")
                .exchange()
                .expectStatus()
                .isOk
                .expectBody()
                .jsonPath("$.data.traceId")
                .value<String> { (it.length to it.all { c -> c in "0123456789abcdef" }) shouldBe (32 to true) }
        }
    })
