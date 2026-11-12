package com.gijun.fds.console.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import com.gijun.fds.console.api.ApiCall
import com.gijun.fds.console.api.ApiException
import com.gijun.fds.console.api.SimApi
import com.gijun.fds.console.format.Format
import com.gijun.fds.console.model.CarryReply
import com.gijun.fds.console.model.EchoReply
import com.gijun.fds.console.ui.AppButton
import com.gijun.fds.console.ui.Badge
import com.gijun.fds.console.ui.Card
import com.gijun.fds.console.ui.CodeBlock
import com.gijun.fds.console.ui.Field
import com.gijun.fds.console.ui.KeyValues
import com.gijun.fds.console.ui.Message
import com.gijun.fds.console.ui.PageHeader
import com.gijun.fds.console.ui.Step
import com.gijun.fds.console.ui.StepState
import com.gijun.fds.console.ui.Steps
import com.gijun.fds.console.ui.Tabs
import com.gijun.fds.console.ui.TextInput
import com.gijun.fds.console.ui.Tone
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Text

private val TABS = listOf("Echo · traffic-bot", "Carry · traffic-bot → fake-pg")

private sealed interface CallState<out T> {
    data object Idle : CallState<Nothing>

    data object Loading : CallState<Nothing>

    data class Success<T>(
        val call: ApiCall<T>,
    ) : CallState<T>

    data class Failure(
        val error: ApiException,
    ) : CallState<Nothing>
}

@Composable
fun ConnectionPage() {
    var tab by remember { mutableStateOf(0) }

    PageHeader(
        title = "연결 확인",
        subtitle = "메시지를 보내 봇과 fake-pg 가 응답하는지, 두 앱의 traceId 가 이어지는지 확인합니다. DB 와 Kafka 는 건드리지 않습니다.",
    )
    Tabs(TABS, tab) { tab = it }
    when (tab) {
        0 -> EchoPanel()
        else -> CarryPanel()
    }
}

@Composable
private fun <T> RequestCard(
    title: String,
    endpoint: String,
    hint: String,
    send: suspend (String) -> ApiCall<T>,
    onState: (CallState<T>) -> Unit,
    state: CallState<T>,
) {
    val scope = rememberCoroutineScope()
    var message by remember { mutableStateOf("안녕") }
    val busy = state is CallState.Loading

    fun submit() {
        if (busy || message.isBlank()) return
        onState(CallState.Loading)
        scope.launch {
            onState(
                try {
                    CallState.Success(send(message))
                } catch (e: CancellationException) {
                    throw e
                } catch (e: ApiException) {
                    CallState.Failure(e)
                } catch (e: Throwable) {
                    CallState.Failure(ApiException(0, null, e.message ?: "요청에 실패했습니다"))
                },
            )
        }
    }

    Card(title = title, aside = { Badge("POST $endpoint", Tone.BRAND) }) {
        Field(label = "보낼 메시지", hint = hint) {
            TextInput(value = message, placeholder = "보낼 내용", enabled = !busy, onSubmit = { submit() }) { message = it }
        }
        Div({ classes("row") }) {
            AppButton("보내기", enabled = message.isNotBlank(), busy = busy) { submit() }
            when (state) {
                is CallState.Success -> Badge("HTTP ${state.call.status} · ${state.call.elapsedMillis}ms", Tone.OK)
                is CallState.Failure -> Badge(if (state.error.status == 0) "연결 실패" else "HTTP ${state.error.status}", Tone.DANGER)
                CallState.Loading -> Badge("보내는 중", Tone.INFO)
                CallState.Idle -> Unit
            }
        }
        if (state is CallState.Failure) {
            Message(
                body = state.error.message ?: "요청에 실패했습니다",
                tone = Tone.DANGER,
                title = state.error.code ?: "요청 실패",
            )
        }
    }
}

@Composable
private fun EchoPanel() {
    var state by remember { mutableStateOf<CallState<EchoReply>>(CallState.Idle) }

    Div({ classes("grid-2") }) {
        RequestCard(
            title = "Echo",
            endpoint = "/api/sim/echo",
            hint = "traffic-bot 이 받은 메시지를 그대로 돌려줍니다. Discord /echo 와 같은 UseCase 입니다.",
            send = { SimApi.echo(it) },
            onState = { state = it },
            state = state,
        )
        Card(title = "응답") {
            when (val current = state) {
                is CallState.Success -> {
                    KeyValues(listOf("message" to current.call.data.message))
                    CodeBlock(current.call.rawBody)
                }
                else -> Div({ classes("muted") }) { Text("메시지를 보내면 응답이 여기에 보입니다.") }
            }
        }
    }
}

@Composable
private fun CarryPanel() {
    var state by remember { mutableStateOf<CallState<CarryReply>>(CallState.Idle) }

    Div({ classes("grid-2") }) {
        RequestCard(
            title = "Carry",
            endpoint = "/api/sim/carry",
            hint = "봇이 메시지를 fake-pg POST /v1/echo 로 보냈다가 두 앱이 받은 시각과 traceId 를 붙여 돌려줍니다. Discord /carry 와 같은 UseCase 입니다.",
            send = { SimApi.carry(it) },
            onState = { state = it },
            state = state,
        )
        Card(title = "경로") {
            Steps(carrySteps(state))
            val current = state
            if (current is CallState.Success) {
                val reply = current.call.data
                val botTrace = reply.trafficBotTraceId
                val linked = botTrace != null && botTrace == reply.fakePgTraceId
                Message(
                    body =
                        if (linked) {
                            "두 앱의 traceId 가 같습니다. traceparent 전파가 동작합니다."
                        } else {
                            "두 앱의 traceId 가 다르거나 비어 있습니다. trace 가 끊겼을 수 있습니다."
                        },
                    tone = if (linked) Tone.OK else Tone.WARN,
                    title = if (linked) "trace 이어짐" else "trace 확인 필요",
                )
                CodeBlock(current.call.rawBody)
            }
        }
    }
}

private fun carrySteps(state: CallState<CarryReply>): List<Step> =
    when (state) {
        CallState.Idle ->
            listOf(Step("콘솔"), Step("traffic-bot"), Step("fake-pg"))
        CallState.Loading ->
            listOf(Step("콘솔", "요청을 보냈습니다", StepState.DONE), Step("traffic-bot", "응답을 기다립니다", StepState.ACTIVE), Step("fake-pg"))
        is CallState.Failure ->
            listOf(
                Step("콘솔", "요청을 보냈습니다", StepState.DONE),
                Step("traffic-bot → fake-pg", state.error.message, StepState.FAILED),
            )
        is CallState.Success -> {
            val reply = state.call.data
            listOf(
                Step("콘솔", "메시지: ${reply.message}", StepState.DONE),
                Step(
                    "traffic-bot",
                    "${Format.instant(reply.trafficBotReceivedAt)} · traceId ${Format.traceId(reply.trafficBotTraceId)}",
                    StepState.DONE,
                ),
                Step(
                    "fake-pg",
                    "${Format.instant(reply.fakePgReceivedAt)} · traceId ${Format.traceId(reply.fakePgTraceId)}",
                    StepState.DONE,
                ),
            )
        }
    }
