package com.gijun.fds.console.page

import androidx.compose.runtime.Composable
import com.gijun.fds.console.Router
import com.gijun.fds.console.nav.MenuItem
import com.gijun.fds.console.ui.AppButton
import com.gijun.fds.console.ui.Badge
import com.gijun.fds.console.ui.ButtonKind
import com.gijun.fds.console.ui.EmptyState
import com.gijun.fds.console.ui.KeyValues
import com.gijun.fds.console.ui.PageHeader
import com.gijun.fds.console.ui.Tone

@Composable
fun PlaceholderPage(item: MenuItem) {
    PageHeader(title = item.label, subtitle = item.summary) {
        Badge("${item.milestone ?: ""} 예정".trim(), Tone.WARN)
    }
    EmptyState(
        title = "아직 열리지 않은 화면입니다",
        body = "이 화면이 부를 API 가 만들어지면 같은 자리에서 열립니다.",
    ) {
        KeyValues(
            listOfNotNull(
                item.milestone?.let { "마일스톤" to it },
                item.source?.let { "근거 문서" to it },
                "경로" to item.path,
            ),
        )
        AppButton("대시보드로", kind = ButtonKind.SECONDARY, small = true) { Router.go("/") }
    }
}

@Composable
fun NotFoundPage(path: String) {
    PageHeader(title = "찾을 수 없는 화면")
    EmptyState(title = "이 주소에는 화면이 없습니다", body = path) {
        AppButton("대시보드로", kind = ButtonKind.SECONDARY, small = true) { Router.go("/") }
    }
}
