package com.gijun.fds.console.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import com.gijun.fds.console.Router
import com.gijun.fds.console.api.ApiException
import com.gijun.fds.console.api.SimApi
import com.gijun.fds.console.format.Format
import com.gijun.fds.console.ui.AppButton
import com.gijun.fds.console.ui.Badge
import com.gijun.fds.console.ui.ButtonKind
import com.gijun.fds.console.ui.Card
import com.gijun.fds.console.ui.EmptyState
import com.gijun.fds.console.ui.KeyValues
import com.gijun.fds.console.ui.Message
import com.gijun.fds.console.ui.PageHeader
import com.gijun.fds.console.ui.ProgressBar
import com.gijun.fds.console.ui.Tile
import com.gijun.fds.console.ui.Tone
import com.gijun.fds.console.ui.polled
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import org.jetbrains.compose.web.dom.Div

private const val POLL_MILLIS = 3_000L
private val KNOWN_KEYS = setOf("runId", "status", "phase")

@Composable
fun RunsPage() {
    val state by polled(POLL_MILLIS) { SimApi.currentRun().data }

    PageHeader(
        title = "실행 현황",
        subtitle = "지금 메모리에 있는 시나리오 실행 하나를 3초마다 다시 읽습니다. 실행 상태의 정본은 봇이고 화면은 상태를 갖지 않습니다.",
    ) {
        Badge("GET /api/sim/runs/current", Tone.BRAND)
    }

    val run = state.value
    val error = state.error as? ApiException
    when {
        !state.loaded -> Message("불러오는 중입니다")
        run != null -> RunPanel(run)
        error != null && error.status == 404 ->
            EmptyState(
                title = "지금 실행이 없습니다",
                body = "시나리오 실행을 시작하면 상태 · 구간 · 진행이 여기에 보입니다. 실행 제어 API 는 M1 에서 열립니다.",
            ) {
                AppButton("시나리오 실행 보기", kind = ButtonKind.SECONDARY, small = true) { Router.go("/sim/scenarios") }
            }
        else ->
            Message(
                body = state.error?.message ?: "실행 상태를 읽지 못했습니다",
                tone = Tone.DANGER,
                title = error?.code ?: "조회 실패",
            )
    }
}

@Composable
private fun RunPanel(run: JsonObject) {
    val status = run.text("status") ?: "-"
    val phase = run.text("phase") ?: "-"
    val counters = run.filterKeys { it !in KNOWN_KEYS }.mapNotNull { (key, value) -> (value as? JsonPrimitive)?.longOrNull?.let { key to it } }

    Card(title = "실행", aside = { Badge(status, statusTone(status)) }) {
        KeyValues(listOf("runId" to (run.text("runId") ?: "-"), "phase" to phase))
        ProgressBar(
            label = if (phase == "CATCH_UP") "따라잡기" else phase,
            percent = if (status == "RUNNING") null else 100,
            caption = status,
            tone =
                when (status) {
                    "COMPLETED" -> Tone.OK
                    "FAILED" -> Tone.DANGER
                    else -> Tone.BRAND
                },
        )
    }
    if (counters.isNotEmpty()) {
        Div({ classes("grid") }) {
            counters.forEach { (key, value) -> Tile(key, Format.count(value)) }
        }
    }
}

private fun JsonObject.text(key: String): String? = (this[key] as? JsonPrimitive)?.contentOrNull

private fun statusTone(status: String): Tone =
    when (status) {
        "RUNNING" -> Tone.INFO
        "COMPLETED" -> Tone.OK
        "STOPPED" -> Tone.WARN
        "FAILED" -> Tone.DANGER
        else -> Tone.NEUTRAL
    }
