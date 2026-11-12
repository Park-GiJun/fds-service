package com.gijun.fds.console.page

import androidx.compose.runtime.Composable
import com.gijun.fds.console.Router
import com.gijun.fds.console.nav.Menu
import com.gijun.fds.console.nav.MenuStatus
import com.gijun.fds.console.ui.AppButton
import com.gijun.fds.console.ui.Badge
import com.gijun.fds.console.ui.ButtonKind
import com.gijun.fds.console.ui.Card
import com.gijun.fds.console.ui.PageHeader
import com.gijun.fds.console.ui.Tile
import com.gijun.fds.console.ui.Tone
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Text

@Composable
fun OverviewPage() {
    val ready = Menu.items.count { it.status == MenuStatus.READY }
    val planned = Menu.items.count { it.status == MenuStatus.PLANNED }

    PageHeader(
        title = "FDS 콘솔",
        subtitle = "승인된 결제 거래를 사용자 개인의 평소 패턴과 비교해 벗어난 거래를 알리는 시스템의 운영 화면입니다.",
    ) {
        AppButton("연결 확인하기") { Router.go("/sim/connection") }
    }

    Div({ classes("grid") }) {
        Tile("쓸 수 있는 화면", ready.toString(), "지금 동작합니다")
        Tile("준비 중인 화면", planned.toString(), "마일스톤에 맞춰 열립니다")
        Tile("메뉴 그룹", Menu.groups.size.toString())
    }

    Menu.groups.filter { it.title != "개요" }.forEach { group ->
        Card(title = group.title) {
            Div({ classes("grid-2") }) {
                group.items.forEach { item ->
                    Div({ classes("tile") }) {
                        Div({ classes("row") }) {
                            Div({ classes("card-title") }) { Text(item.label) }
                            when (item.status) {
                                MenuStatus.READY -> Badge("사용 가능", Tone.OK)
                                MenuStatus.PLANNED -> Badge("${item.milestone ?: ""} 예정".trim())
                            }
                        }
                        Div({ classes("muted") }) { Text(item.summary) }
                        Div {
                            AppButton("열기", kind = ButtonKind.SECONDARY, small = true) { Router.go(item.path) }
                        }
                    }
                }
            }
        }
    }
}
