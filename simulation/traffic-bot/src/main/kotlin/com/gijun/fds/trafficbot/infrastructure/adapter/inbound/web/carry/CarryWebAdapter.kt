package com.gijun.fds.trafficbot.infrastructure.adapter.inbound.web.carry

import com.gijun.fds.shared.infrastructure.tracing.TraceIds
import com.gijun.fds.shared.web.ApiResponse
import com.gijun.fds.trafficbot.application.port.inbound.CarryMessageUseCase
import com.gijun.fds.trafficbot.infrastructure.adapter.inbound.web.carry.dto.CarryMessageRequest
import com.gijun.fds.trafficbot.infrastructure.adapter.inbound.web.carry.dto.CarryMessageResponse
import io.micrometer.tracing.Tracer
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController

@RestController
@RequestMapping("/api/sim/carry")
class CarryWebAdapter(
    private val carryMessageUseCase: CarryMessageUseCase,
    private val tracer: Tracer,
) {
    @PostMapping
    suspend fun carryMessage(
        @RequestBody request: CarryMessageRequest,
    ): ApiResponse<CarryMessageResponse> {
        val result = carryMessageUseCase.carryMessage(request.toCommand())
        return ApiResponse.ok(CarryMessageResponse.from(result, TraceIds.current(tracer)))
    }
}
