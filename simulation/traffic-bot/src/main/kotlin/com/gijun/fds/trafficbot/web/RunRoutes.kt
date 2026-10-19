package com.gijun.fds.trafficbot.web

import com.gijun.fds.trafficbot.run.RunRegistry
import io.ktor.http.HttpStatusCode
import io.ktor.server.request.receive
import io.ktor.server.response.respond
import io.ktor.server.routing.Route
import io.ktor.server.routing.RoutingCall
import io.ktor.server.routing.get
import io.ktor.server.routing.patch
import io.ktor.server.routing.post
import io.ktor.server.routing.route

/**
 * 제어 API (SIM001 §5.1). FDS 경로 규칙 `/api/<svc>/…`의 `<svc>` 자리에 `sim`을 쓴다.
 * HTTP 를 벗겨 [RunRegistry]를 부르는 일만 한다. 상태 판단(409 등)은 registry 가 한다.
 */
fun Route.runRoutes(registry: RunRegistry) {
    route("/api/sim/runs") {
        post {
            val request = call.receive<StartRunRequest>()
            val run = registry.startRun(request.toCommand())
            call.respond(HttpStatusCode.Created, StartRunResponse(run.runId))
        }
        get("/{runId}") {
            call.respond(RunResponse.from(registry.getRun(call.runId())))
        }
        patch("/{runId}/rate") {
            val request = call.receive<UpdateRateRequest>()
            call.respond(RunResponse.from(registry.updateRate(call.runId(), request.tps)))
        }
        post("/{runId}/injections") {
            val request = call.receive<InjectScenarioRequest>()
            val run = registry.injectScenario(call.runId(), request.scenario, request.count)
            call.respond(HttpStatusCode.Accepted, InjectScenarioResponse(run.runId, request.scenario, request.count))
        }
        post("/{runId}/stop") {
            call.respond(RunResponse.from(registry.stopRun(call.runId())))
        }
    }
}

private fun RoutingCall.runId(): String = requireNotNull(parameters["runId"]) { "경로에 runId 가 없다" }
