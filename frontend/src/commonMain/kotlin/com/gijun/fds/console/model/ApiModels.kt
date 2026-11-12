package com.gijun.fds.console.model

import kotlinx.serialization.Serializable

@Serializable
data class ApiEnvelope<T>(
    val data: T? = null,
    val error: ApiErrorBody? = null,
)

@Serializable
data class ApiErrorBody(
    val code: String,
    val message: String,
)

@Serializable
data class MessageRequest(
    val message: String,
)

@Serializable
data class EchoReply(
    val message: String,
)

@Serializable
data class CarryReply(
    val message: String,
    val trafficBotReceivedAt: String,
    val trafficBotTraceId: String? = null,
    val fakePgReceivedAt: String,
    val fakePgTraceId: String? = null,
)
