package com.gijun.fds.console.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

data class Polled<T>(
    val value: T? = null,
    val error: Throwable? = null,
    val loaded: Boolean = false,
)

@Composable
fun <T> polled(
    intervalMillis: Long,
    load: suspend () -> T,
): State<Polled<T>> {
    val state = remember { mutableStateOf(Polled<T>()) }
    LaunchedEffect(intervalMillis) {
        while (true) {
            state.value =
                try {
                    Polled(value = load(), loaded = true)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Throwable) {
                    Polled(error = e, loaded = true)
                }
            delay(intervalMillis)
        }
    }
    return state
}
