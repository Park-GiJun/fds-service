package com.gijun.fds.fakepg.infrastructure.adapter.inbound.web.echo

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.slf4j.MDC
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RestController

@RestController
class MdcProbeWebAdapter {
    @GetMapping("/test/mdc")
    suspend fun probe(): Map<String, String?> {
        val before = MDC.get("traceId")
        delay(20)
        val afterDelay = MDC.get("traceId")
        val onOtherDispatcher = withContext(Dispatchers.Default) { MDC.get("traceId") }
        return mapOf("before" to before, "afterDelay" to afterDelay, "onOtherDispatcher" to onOtherDispatcher)
    }
}
