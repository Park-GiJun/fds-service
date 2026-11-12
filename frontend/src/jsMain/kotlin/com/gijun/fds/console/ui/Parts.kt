package com.gijun.fds.console.ui

import androidx.compose.runtime.Composable
import org.jetbrains.compose.web.attributes.InputType
import org.jetbrains.compose.web.attributes.disabled
import org.jetbrains.compose.web.attributes.placeholder
import org.jetbrains.compose.web.css.percent
import org.jetbrains.compose.web.css.width
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.H1
import org.jetbrains.compose.web.dom.H2
import org.jetbrains.compose.web.dom.Img
import org.jetbrains.compose.web.dom.Input
import org.jetbrains.compose.web.dom.Label
import org.jetbrains.compose.web.dom.Li
import org.jetbrains.compose.web.dom.P
import org.jetbrains.compose.web.dom.Pre
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Table
import org.jetbrains.compose.web.dom.Tbody
import org.jetbrains.compose.web.dom.Td
import org.jetbrains.compose.web.dom.Text
import org.jetbrains.compose.web.dom.TextArea
import org.jetbrains.compose.web.dom.Th
import org.jetbrains.compose.web.dom.Thead
import org.jetbrains.compose.web.dom.Tr
import org.jetbrains.compose.web.dom.Ul

enum class Tone(
    val suffix: String?,
) {
    NEUTRAL(null),
    BRAND("brand"),
    OK("ok"),
    WARN("warn"),
    DANGER("danger"),
    INFO("info"),
}

enum class ButtonKind(
    val className: String,
) {
    PRIMARY("btn-primary"),
    SECONDARY("btn-secondary"),
    GHOST("btn-ghost"),
    DANGER("btn-danger"),
}

enum class StepState(
    val className: String?,
    val mark: String?,
) {
    PENDING(null, null),
    ACTIVE("active", null),
    DONE("done", "✓"),
    FAILED("failed", "!"),
}

data class Step(
    val title: String,
    val detail: String? = null,
    val state: StepState = StepState.PENDING,
)

@Composable
fun Logo(compact: Boolean = false) {
    Span({ classes("logo") }) {
        Img(src = "/logo.svg", alt = "") { attr("aria-hidden", "true") }
        if (!compact) {
            Span({ classes("logo-word") }) {
                Text("FDS")
                Span { Text(" 콘솔") }
            }
        }
    }
}

@Composable
fun PageHeader(
    title: String,
    subtitle: String? = null,
    actions: (@Composable () -> Unit)? = null,
) {
    Div({ classes("page-header") }) {
        Div({ classes("page-header-text") }) {
            H1({ classes("page-title") }) { Text(title) }
            if (subtitle != null) P({ classes("page-subtitle") }) { Text(subtitle) }
        }
        if (actions != null) Div({ classes("page-actions") }) { actions() }
    }
}

@Composable
fun Card(
    title: String? = null,
    aside: (@Composable () -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    Div({ classes("card") }) {
        if (title != null || aside != null) {
            Div({ classes("card-head") }) {
                H2({ classes("card-title") }) { Text(title.orEmpty()) }
                if (aside != null) aside()
            }
        }
        Div({ classes("card-body") }) { content() }
    }
}

@Composable
fun Tile(
    label: String,
    value: String,
    hint: String? = null,
) {
    Div({ classes("tile") }) {
        Span({ classes("tile-label") }) { Text(label) }
        Span({ classes("tile-value") }) { Text(value) }
        if (hint != null) Span({ classes("tile-hint") }) { Text(hint) }
    }
}

@Composable
fun AppButton(
    label: String,
    kind: ButtonKind = ButtonKind.PRIMARY,
    small: Boolean = false,
    enabled: Boolean = true,
    busy: Boolean = false,
    onClick: () -> Unit,
) {
    Button({
        classes("btn", kind.className)
        if (small) classes("btn-sm")
        if (!enabled || busy) disabled()
        onClick { onClick() }
    }) {
        if (busy) Spinner()
        Text(label)
    }
}

@Composable
fun Badge(
    label: String,
    tone: Tone = Tone.NEUTRAL,
) {
    Span({
        classes("badge")
        tone.suffix?.let { classes("badge-$it") }
    }) { Text(label) }
}

@Composable
fun Message(
    body: String,
    tone: Tone = Tone.INFO,
    title: String? = null,
) {
    Div({
        classes("message")
        tone.suffix?.let { classes("message-$it") }
        attr("role", if (tone == Tone.DANGER) "alert" else "status")
    }) {
        Div {
            if (title != null) Div({ classes("message-title") }) { Text(title) }
            Div({ classes("message-body") }) { Text(body) }
        }
    }
}

@Composable
fun Spinner() {
    Span({
        classes("spinner")
        attr("aria-hidden", "true")
    })
}

@Composable
fun Field(
    label: String,
    hint: String? = null,
    content: @Composable () -> Unit,
) {
    Label(attrs = { classes("field") }) {
        Span({ classes("field-label") }) { Text(label) }
        content()
        if (hint != null) Span({ classes("field-hint") }) { Text(hint) }
    }
}

@Composable
fun TextInput(
    value: String,
    placeholder: String = "",
    enabled: Boolean = true,
    onSubmit: (() -> Unit)? = null,
    onChange: (String) -> Unit,
) {
    Input(InputType.Text) {
        classes("input")
        value(value)
        placeholder(placeholder)
        if (!enabled) disabled()
        onInput { onChange(it.value) }
        if (onSubmit != null) {
            onKeyDown { if (it.key == "Enter") onSubmit() }
        }
    }
}

@Composable
fun TextBox(
    value: String,
    placeholder: String = "",
    enabled: Boolean = true,
    onChange: (String) -> Unit,
) {
    TextArea(value) {
        classes("textarea")
        placeholder(placeholder)
        if (!enabled) disabled()
        onInput { onChange(it.value) }
    }
}

@Composable
fun Tabs(
    tabs: List<String>,
    selected: Int,
    onSelect: (Int) -> Unit,
) {
    Div({
        classes("tabs")
        attr("role", "tablist")
    }) {
        tabs.forEachIndexed { index, label ->
            Button({
                classes("tab")
                if (index == selected) classes("active")
                attr("role", "tab")
                attr("aria-selected", (index == selected).toString())
                onClick { onSelect(index) }
            }) { Text(label) }
        }
    }
}

@Composable
fun DataTable(
    headers: List<String>,
    rows: List<List<String>>,
) {
    Div({ classes("table-wrap") }) {
        Table({ classes("table") }) {
            Thead {
                Tr { headers.forEach { Th { Text(it) } } }
            }
            Tbody {
                rows.forEach { row ->
                    Tr { row.forEach { Td { Text(it) } } }
                }
            }
        }
    }
}

@Composable
fun KeyValues(pairs: List<Pair<String, String>>) {
    Div({ classes("kv") }) {
        pairs.forEach { (key, value) ->
            Span({ classes("muted") }) { Text(key) }
            Span({ classes("mono") }) { Text(value) }
        }
    }
}

@Composable
fun ProgressBar(
    label: String,
    percent: Int?,
    caption: String? = null,
    tone: Tone = Tone.BRAND,
) {
    Div({ classes("progress") }) {
        Div({ classes("progress-head") }) {
            Span { Text(label) }
            Span { Text(caption ?: percent?.let { "$it%" } ?: "진행 중") }
        }
        Div({
            classes("progress-track")
            attr("role", "progressbar")
            if (percent != null) attr("aria-valuenow", percent.toString())
        }) {
            Div({
                classes("progress-fill")
                when (tone) {
                    Tone.OK -> classes("ok")
                    Tone.DANGER -> classes("danger")
                    else -> Unit
                }
                if (percent == null) {
                    classes("indeterminate")
                } else {
                    style { width(percent.coerceIn(0, 100).percent) }
                }
            })
        }
    }
}

@Composable
fun Steps(steps: List<Step>) {
    Ul({ classes("steps") }) {
        steps.forEachIndexed { index, step ->
            Li({
                classes("step")
                step.state.className?.let { classes(it) }
            }) {
                Span({ classes("step-mark") }) { Text(step.state.mark ?: (index + 1).toString()) }
                Div {
                    Div({ classes("step-title") }) { Text(step.title) }
                    if (step.detail != null) Div({ classes("step-detail") }) { Text(step.detail) }
                }
            }
        }
    }
}

@Composable
fun CodeBlock(text: String) {
    Pre({ classes("code") }) { Text(text) }
}

@Composable
fun EmptyState(
    title: String,
    body: String,
    action: (@Composable () -> Unit)? = null,
) {
    Div({ classes("empty") }) {
        Div({ classes("empty-title") }) { Text(title) }
        Div { Text(body) }
        if (action != null) action()
    }
}
