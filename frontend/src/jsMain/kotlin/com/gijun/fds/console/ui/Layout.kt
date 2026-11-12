package com.gijun.fds.console.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import com.gijun.fds.console.Router
import com.gijun.fds.console.Theme
import com.gijun.fds.console.nav.Menu
import com.gijun.fds.console.nav.MenuItem
import com.gijun.fds.console.nav.MenuStatus
import org.jetbrains.compose.web.dom.A
import org.jetbrains.compose.web.dom.Aside
import org.jetbrains.compose.web.dom.B
import org.jetbrains.compose.web.dom.Button
import org.jetbrains.compose.web.dom.Div
import org.jetbrains.compose.web.dom.Footer
import org.jetbrains.compose.web.dom.Header
import org.jetbrains.compose.web.dom.Main
import org.jetbrains.compose.web.dom.Nav
import org.jetbrains.compose.web.dom.Span
import org.jetbrains.compose.web.dom.Text

private const val VERSION_LABEL = "fds-console"

@Composable
fun Shell(content: @Composable () -> Unit) {
    var navOpen by remember { mutableStateOf(false) }
    val current = Menu.find(Router.path)

    Div({
        classes("shell")
        if (navOpen) classes("nav-open")
    }) {
        Sidebar(current) { navOpen = false }
        Div({
            classes("sidebar-backdrop")
            onClick { navOpen = false }
        })
        Div({ classes("shell-main") }) {
            TopBar(current) { navOpen = !navOpen }
            Main({ classes("content") }) { content() }
            BottomBar()
        }
    }
}

@Composable
private fun Sidebar(
    current: MenuItem?,
    onNavigate: () -> Unit,
) {
    Aside({ classes("sidebar") }) {
        A(href = "/", attrs = {
            classes("sidebar-brand")
            onClick {
                it.preventDefault()
                Router.go("/")
                onNavigate()
            }
        }) { Logo() }
        Nav({
            classes("sidebar-nav")
            attr("aria-label", "주 메뉴")
        }) {
            Menu.groups.forEach { group ->
                Div {
                    Div({ classes("nav-group-title") }) { Text(group.title) }
                    group.items.forEach { item -> NavLink(item, item == current, onNavigate) }
                }
            }
        }
        Div({ classes("sidebar-foot") }) { Text("결제 이상거래 탐지 시스템") }
    }
}

@Composable
private fun NavLink(
    item: MenuItem,
    active: Boolean,
    onNavigate: () -> Unit,
) {
    A(href = item.path, attrs = {
        classes("nav-item")
        if (active) {
            classes("active")
            attr("aria-current", "page")
        }
        onClick {
            it.preventDefault()
            Router.go(item.path)
            onNavigate()
        }
    }) {
        Span({ classes("nav-dot") })
        Span({ classes("nav-label") }) { Text(item.label) }
        if (item.status == MenuStatus.PLANNED) Badge(item.milestone ?: "예정")
    }
}

@Composable
private fun TopBar(
    current: MenuItem?,
    onToggleNav: () -> Unit,
) {
    Header({ classes("header") }) {
        Button({
            classes("btn", "btn-ghost", "btn-icon", "menu-toggle")
            attr("aria-label", "메뉴 열기")
            onClick { onToggleNav() }
        }) { Text("☰") }
        Div({ classes("header-crumbs") }) {
            val group = current?.let { Menu.groupOf(it) }
            if (group != null) {
                Span({ classes("crumb-group") }) { Text(group.title) }
                Span({ classes("crumb-group") }) { Text("/") }
            }
            B { Text(current?.label ?: "찾을 수 없는 화면") }
        }
        Div({ classes("header-spacer") })
        Badge("시뮬레이션 전용", Tone.BRAND)
        Button({
            classes("btn", "btn-ghost", "btn-sm")
            attr("aria-label", "테마 바꾸기")
            onClick { Theme.toggle() }
        }) { Text(if (Theme.isDark) "라이트" else "다크") }
    }
}

@Composable
private fun BottomBar() {
    Footer({ classes("footer") }) {
        Span { Text(VERSION_LABEL) }
        Span { Text("실제 결제사 연동 없음 · 거래는 전부 트래픽 봇이 만든다") }
        Div({ classes("footer-spacer") })
        Span { Text("제어 API 의 클라이언트 · 화면이 하는 일은 curl 로도 할 수 있다") }
    }
}
