package com.gijun.fds.console.page

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.gijun.fds.console.Theme
import com.gijun.fds.console.ThemeMode
import com.gijun.fds.console.ui.AppButton
import com.gijun.fds.console.ui.Badge
import com.gijun.fds.console.ui.ButtonKind
import com.gijun.fds.console.ui.Card
import com.gijun.fds.console.ui.CodeBlock
import com.gijun.fds.console.ui.DataTable
import com.gijun.fds.console.ui.EmptyState
import com.gijun.fds.console.ui.Field
import com.gijun.fds.console.ui.KeyValues
import com.gijun.fds.console.ui.Logo
import com.gijun.fds.console.ui.Message
import com.gijun.fds.console.ui.PageHeader
import com.gijun.fds.console.ui.ProgressBar
import com.gijun.fds.console.ui.Step
import com.gijun.fds.console.ui.StepState
import com.gijun.fds.console.ui.Steps
import com.gijun.fds.console.ui.Tabs
import com.gijun.fds.console.ui.TextBox
import com.gijun.fds.console.ui.TextInput
import com.gijun.fds.console.ui.Tile
import com.gijun.fds.console.ui.Tone
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

private val SECTIONS = listOf("기초", "컴포넌트", "패턴")

private val COLOR_TOKENS =
    listOf(
        "--brand" to "주 색 · 주요 버튼",
        "--brand-soft" to "선택된 메뉴 · 강조 배경",
        "--bg" to "화면 배경",
        "--surface" to "카드 · 사이드바",
        "--surface-sunken" to "표 머리 · 코드",
        "--border" to "경계선",
        "--text" to "본문",
        "--text-muted" to "보조 글자",
        "--ok" to "정상 · 완료",
        "--warn" to "주의 · MEDIUM",
        "--danger" to "실패 · HIGH",
        "--info" to "진행 · LOW",
    )

private val TYPE_TOKENS =
    listOf(
        "--text-2xl" to "화면 제목 26",
        "--text-xl" to "수치 20",
        "--text-lg" to "카드 제목 16",
        "--text-md" to "본문 14",
        "--text-sm" to "표 · 보조 13",
        "--text-xs" to "라벨 12",
    )

@Composable
fun DesignSystemPage() {
    var section by remember { mutableStateOf(0) }

    PageHeader(
        title = "디자인 시스템",
        subtitle = "콘솔 화면은 여기 있는 토큰과 컴포넌트만으로 만듭니다. 색은 styles.css 의 CSS 변수이고 라이트 · 다크를 함께 정의합니다.",
    ) {
        ThemeMode.entries.forEach { mode ->
            AppButton(
                label = mode.label,
                kind = if (Theme.mode == mode) ButtonKind.PRIMARY else ButtonKind.SECONDARY,
                small = true,
            ) { Theme.apply(mode) }
        }
    }
    Tabs(SECTIONS, section) { section = it }
    when (section) {
        0 -> Foundations()
        1 -> Components()
        else -> Patterns()
    }
}

@Composable
private fun Foundations() {
    Card(title = "로고") {
        Div({ classes("row") }) {
            Logo()
            Logo(compact = true)
        }
        Div({ classes("muted") }) { Text("평소 흐름 위로 한 번 튀는 금액(이상 거래)을 선 하나로 그렸습니다. 튄 지점에만 강조색 점을 둡니다.") }
    }
    Card(title = "색") {
        Div({ classes("swatches") }) {
            COLOR_TOKENS.forEach { (token, use) ->
                Div({ classes("swatch") }) {
                    Div({
                        classes("swatch-chip")
                        style { property("background-color", "var($token)") }
                    })
                    Div({ classes("swatch-meta") }) {
                        Div { Text(use) }
                        Div({ classes("mono") }) { Text(token) }
                    }
                }
            }
        }
    }
    Card(title = "글자") {
        Div({ classes("stack") }) {
            TYPE_TOKENS.forEach { (token, use) ->
                Div({ classes("row") }) {
                    Span({ style { property("font-size", "var($token)") } }) { Text("이상 거래 탐지 Fds 1,000,000") }
                    Span({ classes("muted", "mono") }) { Text("$token · $use") }
                }
            }
            Div({ classes("mono") }) { Text("식별자는 고정폭: pg_01JAH7Q4ZK3V9X2M5N8P6R1T0W") }
        }
    }
}

@Composable
private fun Components() {
    var text by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }

    Card(title = "버튼") {
        Div({ classes("row") }) {
            AppButton("주요 동작") {}
            AppButton("보조 동작", kind = ButtonKind.SECONDARY) {}
            AppButton("조용한 동작", kind = ButtonKind.GHOST) {}
            AppButton("위험한 동작", kind = ButtonKind.DANGER) {}
            AppButton("진행 중", busy = true) {}
            AppButton("비활성", enabled = false) {}
            AppButton("작게", kind = ButtonKind.SECONDARY, small = true) {}
        }
    }
    Card(title = "배지") {
        Div({ classes("row") }) {
            Badge("기본")
            Badge("RUNNING", Tone.INFO)
            Badge("COMPLETED", Tone.OK)
            Badge("STOPPED", Tone.WARN)
            Badge("FAILED", Tone.DANGER)
            Badge("POST /api/sim/echo", Tone.BRAND)
        }
        Div({ classes("row") }) {
            Badge("LOW", Tone.INFO)
            Badge("MEDIUM", Tone.WARN)
            Badge("HIGH", Tone.DANGER)
        }
    }
    Card(title = "알림 문구") {
        Message("정보를 알립니다.", Tone.INFO, "정보")
        Message("요청이 끝났습니다.", Tone.OK, "완료")
        Message("확인이 필요합니다.", Tone.WARN, "주의")
        Message("요청에 실패했습니다.", Tone.DANGER, "실패")
    }
    Card(title = "입력") {
        Div({ classes("grid-2") }) {
            Field(label = "한 줄 입력", hint = "Enter 로 보낼 수 있습니다") {
                TextInput(value = text, placeholder = "보낼 내용") { text = it }
            }
            Field(label = "여러 줄 입력") {
                TextBox(value = note, placeholder = "메모") { note = it }
            }
        }
    }
    Card(title = "수치 · 진행") {
        Div({ classes("grid") }) {
            Tile("승인", "12,067", "정답과 1:1")
            Tile("처리량", "150 tps")
            Tile("구간", "CATCH_UP")
        }
        ProgressBar("따라잡기", 64)
        ProgressBar("완료", 100, tone = Tone.OK)
        ProgressBar("진행률을 모를 때", null)
    }
}

@Composable
private fun Patterns() {
    Card(title = "표") {
        DataTable(
            headers = listOf("txnId", "사용자", "금액", "판정"),
            rows =
                listOf(
                    listOf("pg_01JAH7Q4ZK…", "u_000123", "1,000,000 KRW", "HIGH"),
                    listOf("pg_01JAH7Q9B2…", "u_000456", "25,000 KRW", "정상"),
                ),
        )
    }
    Card(title = "키 · 값") {
        KeyValues(listOf("runId" to "0192f0c4-7a1e-7000-8000-000000000001", "phase" to "CATCH_UP"))
    }
    Card(title = "단계") {
        Steps(
            listOf(
                Step("콘솔", "요청을 보냈습니다", StepState.DONE),
                Step("traffic-bot", "응답을 기다립니다", StepState.ACTIVE),
                Step("fake-pg"),
                Step("실패한 단계", "timeout", StepState.FAILED),
            ),
        )
    }
    Card(title = "코드 · 응답 본문") {
        CodeBlock("""{"data":{"message":"안녕"}}""")
    }
    Card(title = "빈 상태") {
        EmptyState(title = "보여 줄 것이 없습니다", body = "무엇이 없는지와 다음에 할 일을 적습니다.") {
            AppButton("다음 동작", kind = ButtonKind.SECONDARY, small = true) {}
        }
    }
}
