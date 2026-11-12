package com.gijun.fds.console.api

import com.gijun.fds.console.model.CarryReply
import com.gijun.fds.console.model.EchoReply
import com.gijun.fds.console.model.MessageRequest
import kotlinx.serialization.json.JsonObject

object SimApi {
    suspend fun echo(message: String): ApiCall<EchoReply> =
        Api.post("/api/sim/echo", body(message), EchoReply.serializer())

    suspend fun carry(message: String): ApiCall<CarryReply> =
        Api.post("/api/sim/carry", body(message), CarryReply.serializer())

    suspend fun currentRun(): ApiCall<JsonObject> = Api.get("/api/sim/runs/current", JsonObject.serializer())

    private fun body(message: String): String =
        Api.json.encodeToString(MessageRequest.serializer(), MessageRequest(message))
}
