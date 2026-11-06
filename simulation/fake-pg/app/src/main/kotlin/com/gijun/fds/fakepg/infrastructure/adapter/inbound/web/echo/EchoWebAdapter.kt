package com.gijun.fds.fakepg.infrastructure.adapter.inbound.web.echo

import com.gijun.fds.fakepg.application.port.inbound.EchoMessageUseCase
import com.gijun.fds.fakepg.infrastructure.adapter.inbound.web.echo.dto.EchoMessageRequest
import com.gijun.fds.fakepg.infrastructure.adapter.inbound.web.echo.dto.EchoMessageResponse
import com.gijun.fds.shared.infrastructure.tracing.TraceIds
import com.gijun.fds.shared.web.ApiResponse
import io.micrometer.tracing.Tracer
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/v1/echo")
class EchoWebAdapter(
    private val echoMessageUseCase: EchoMessageUseCase,
    private val tracer: Tracer,
) {
    @PostMapping
    suspend fun echoMessage(
        @RequestBody request: EchoMessageRequest,
    ): ApiResponse<EchoMessageResponse> {
        val result = echoMessageUseCase.echoMessage(request.toCommand())
        return ApiResponse.ok(EchoMessageResponse.from(result, TraceIds.current(tracer)))
    }
}
