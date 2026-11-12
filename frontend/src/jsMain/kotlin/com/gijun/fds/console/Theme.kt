package com.gijun.fds.console

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window

enum class ThemeMode(
    val attribute: String?,
    val label: String,
) {
    SYSTEM(null, "시스템"),
    LIGHT("light", "라이트"),
    DARK("dark", "다크"),
}

object Theme {
    private const val STORAGE_KEY = "fds-theme"

    var mode by mutableStateOf(read())
        private set

    val isDark: Boolean
        get() =
            when (mode) {
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
                ThemeMode.SYSTEM -> window.matchMedia("(prefers-color-scheme: dark)").matches
            }

    fun toggle() {
        apply(if (isDark) ThemeMode.LIGHT else ThemeMode.DARK)
    }

    fun apply(next: ThemeMode) {
        mode = next
        val root = document.documentElement ?: return
        val attribute = next.attribute
        if (attribute == null) {
            root.removeAttribute("data-theme")
            runCatching { localStorage.removeItem(STORAGE_KEY) }
        } else {
            root.setAttribute("data-theme", attribute)
            runCatching { localStorage.setItem(STORAGE_KEY, attribute) }
        }
    }

    private fun read(): ThemeMode {
        val stored = runCatching { localStorage.getItem(STORAGE_KEY) }.getOrNull()
        return ThemeMode.entries.firstOrNull { it.attribute == stored } ?: ThemeMode.SYSTEM
    }
}
