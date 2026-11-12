package com.gijun.fds.console

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.gijun.fds.console.nav.Menu
import kotlinx.browser.window

object Router {
    var path by mutableStateOf(Menu.normalize(window.location.pathname))
        private set

    fun start() {
        window.addEventListener("popstate", { path = Menu.normalize(window.location.pathname) })
    }

    fun go(target: String) {
        val next = Menu.normalize(target)
        if (next == path) return
        window.history.pushState(null, "", next)
        path = next
        window.scrollTo(0.0, 0.0)
    }
}
