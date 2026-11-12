package com.gijun.fds.trafficbot.infrastructure.adapter.outbound.client.fakepg

import com.gijun.fds.shared.web.ApiResponse
import com.gijun.fds.trafficbot.shared.domain.exception.FakePgUnavailableException
import io.kotest.assertions.throwables.shouldThrow
import io.kotest.core.spec.style.FunSpec
import io.kotest.matchers.shouldBe
import java.net.ConnectException
import java.net.URI
import java.time.Instant
import org.springframework.http.HttpHeaders
import org.springframework.http.HttpMethod
import org.springframework.web.reactive.function.client.WebClientRequestException

class EchoQueryClientAdapterTest :
    FunSpec({
        test("fake-pg 응답을 포트 결과로 바꾼다") {
            val at = Instant.parse("2026-11-07T03:12:45.140Z")
            val client =
                object : FakePgHttpClient {
                    override suspend fun echo(request: FakePgEchoRequest): ApiResponse<FakePgEchoResponse> =
                        ApiResponse.ok(FakePgEchoResponse(request.message, at, "trace"))
                }

            val reply = EchoQueryClientAdapter(client).echoAtFakePg("안녕")

            reply.message shouldBe "안녕"
            reply.receivedAt shouldBe at
            reply.traceId shouldBe "trace"
        }

        test("연결 실패는 FakePgUnavailableException 으로 바꾼다") {
            val client =
                object : FakePgHttpClient {
                    override suspend fun echo(request: FakePgEchoRequest): ApiResponse<FakePgEchoResponse> =
                        throw WebClientRequestException(
                            ConnectException("refused"),
                            HttpMethod.POST,
                            URI.create("http://fake-pg/v1/echo"),
                            HttpHeaders.EMPTY,
                        )
                }

            shouldThrow<FakePgUnavailableException> { EchoQueryClientAdapter(client).echoAtFakePg("안녕") }
        }
    })
