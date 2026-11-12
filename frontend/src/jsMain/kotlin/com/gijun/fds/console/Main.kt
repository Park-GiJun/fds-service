package com.gijun.fds.console

import androidx.compose.runtime.Composable
import com.gijun.fds.console.nav.Menu
import com.gijun.fds.console.nav.MenuStatus
import com.gijun.fds.console.page.ConnectionPage
import com.gijun.fds.console.page.DesignSystemPage
import com.gijun.fds.console.page.NotFoundPage
import com.gijun.fds.console.page.OverviewPage
import com.gijun.fds.console.page.PlaceholderPage
import com.gijun.fds.console.page.RunsPage
import com.gijun.fds.console.ui.Shell
import org.jetbrains.compose.web.renderComposable

fun main() {
    Router.start()
    renderComposable(rootElementId = "root") {
        Shell { Page(Router.path) }
    }
}

@Composable
private fun Page(path: String) {
    val item = Menu.find(path)
    when {
        item == null -> NotFoundPage(path)
        item.status == MenuStatus.PLANNED -> PlaceholderPage(item)
        item.path == "/" -> OverviewPage()
        item.path == "/sim/connection" -> ConnectionPage()
        item.path == "/sim/runs" -> RunsPage()
        item.path == "/system/design" -> DesignSystemPage()
        else -> PlaceholderPage(item)
    }
}
