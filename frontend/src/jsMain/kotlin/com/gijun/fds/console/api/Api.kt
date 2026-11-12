package com.gijun.fds.console.api

import com.gijun.fds.console.model.ApiEnvelope
import kotlinx.browser.window
import kotlinx.coroutines.await
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import org.w3c.fetch.Headers
import org.w3c.fetch.RequestInit
import org.w3c.fetch.Response

class ApiException(
    val status: Int,
    val code: String?,
    message: String,
) : Exception(message)

data class ApiCall<T>(
    val data: T,
    val status: Int,
    val elapsedMillis: Int,
    val rawBody: String,
)

object Api {
    val json = Json { ignoreUnknownKeys = true }

    suspend fun <T> post(
        path: String,
        body: String,
        serializer: KSerializer<T>,
    ): ApiCall<T> =
        call(
            path,
            RequestInit(
                method = "POST",
                headers = Headers().apply { append("Content-Type", "application/json") },
                body = body,
            ),
            serializer,
        )

    suspend fun <T> get(
        path: String,
        serializer: KSerializer<T>,
    ): ApiCall<T> = call(path, RequestInit(method = "GET"), serializer)

    private suspend fun <T> call(
        path: String,
        init: RequestInit,
        serializer: KSerializer<T>,
    ): ApiCall<T> {
        val startedAt = window.performance.now()
        val response: Response =
            try {
                window.fetch(path, init).await()
            } catch (e: Throwable) {
                throw ApiException(0, null, "서버에 닿지 못했습니다. traffic-bot 이 떠 있는지 확인하세요.")
            }
        val text = response.text().await()
        val elapsed = (window.performance.now() - startedAt).toInt()
        val status = response.status.toInt()
        val envelope =
            runCatching { json.decodeFromString(ApiEnvelope.serializer(serializer), text) }.getOrNull()

        val data = envelope?.data
        if (response.ok && data != null) return ApiCall(data, status, elapsed, text)

        val error = envelope?.error
        throw ApiException(
            status = status,
            code = error?.code,
            message = error?.message ?: "요청에 실패했습니다 (HTTP $status)",
        )
    }
}
