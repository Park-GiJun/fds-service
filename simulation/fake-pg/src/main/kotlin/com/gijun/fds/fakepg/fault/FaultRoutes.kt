package com.gijun.fds.fakepg.fault

import com.gijun.fds.fakepg.InvalidFaultSettingsException
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.get
import io.ktor.server.routing.put
import io.ktor.server.routing.route
import kotlinx.coroutines.CancellationException

/**
 * 장애 주입 런타임 토글 `GET/PUT /api/fakepg/faults` (SIM001 §6.3). PUT 은 설정 전체를 바꾼다.
 * 호스트에 노출하지 않는다 (SIM001 §5.2).
 */
fun Route.faultRoutes(faults: FaultInjector) {
    route("/api/fakepg/faults") {
        get {
            call.respond(FaultSettingsResponse.from(faults.settings()))
        }
        put {
            val body =
                try {
                    call.receive<FaultSettingsBody>()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    throw InvalidFaultSettingsException("장애 주입 설정을 읽지 못했다: ${e.message}")
                }
            faults.replace(body.toSettings())
            call.respond(FaultSettingsResponse.from(faults.settings()))
        }
    }
}

data class FaultSettingsBody(
    val latency: LatencyFaultDto,
    val declineRate: Double,
    val duplicateRate: Double,
    val reorder: ReorderFaultDto,
) {
    fun toSettings(): FaultSettings =
        try {
            FaultSettings(
                latency = LatencyFault(latency.distribution, latency.meanMs),
                declineRate = declineRate,
                duplicateRate = duplicateRate,
                reorder = ReorderFault(reorder.rate, reorder.delayMs),
            )
        } catch (e: IllegalArgumentException) {
            throw InvalidFaultSettingsException(e.message ?: "장애 주입 설정이 범위를 벗어났다")
        }
}

data class LatencyFaultDto(
    val distribution: LatencyDistribution,
    val meanMs: Long,
)

data class ReorderFaultDto(
    val rate: Double,
    val delayMs: Long,
)

data class FaultSettingsResponse(
    val latency: LatencyFaultDto,
    val declineRate: Double,
    val duplicateRate: Double,
    val reorder: ReorderFaultDto,
    val anyEnabled: Boolean,
) {
    companion object {
        fun from(settings: FaultSettings): FaultSettingsResponse =
            FaultSettingsResponse(
                latency = LatencyFaultDto(settings.latency.distribution, settings.latency.meanMs),
                declineRate = settings.declineRate,
                duplicateRate = settings.duplicateRate,
                reorder = ReorderFaultDto(settings.reorder.rate, settings.reorder.delayMs),
                anyEnabled = settings.anyEnabled,
            )
    }
}
