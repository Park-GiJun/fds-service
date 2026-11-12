package com.gijun.fds.console

import com.gijun.fds.console.format.Format
import kotlin.test.Test
import kotlin.test.assertEquals

class FormatTest {
    @Test
    fun `Instant 문자열을 날짜 시각 밀리초로 보여 준다`() {
        assertEquals("2026-11-07 03:12:45.123 UTC", Format.instant("2026-11-07T03:12:45.123456Z"))
        assertEquals("2026-11-07 03:12:45 UTC", Format.instant("2026-11-07T03:12:45Z"))
        assertEquals("어제", Format.instant("어제"))
    }

    @Test
    fun `traceId 가 없으면 대시로 보여 준다`() {
        assertEquals("-", Format.traceId(null))
        assertEquals("-", Format.traceId(""))
        assertEquals("4bf92f35", Format.traceId("4bf92f35"))
    }

    @Test
    fun `숫자에 천 단위 쉼표를 넣는다`() {
        assertEquals("0", Format.count(0))
        assertEquals("999", Format.count(999))
        assertEquals("12,067", Format.count(12067))
        assertEquals("-1,000", Format.count(-1000))
    }

    @Test
    fun `진행률은 0 에서 100 사이다`() {
        assertEquals(0, Format.percent(5, 0))
        assertEquals(50, Format.percent(5, 10))
        assertEquals(100, Format.percent(20, 10))
    }
}
