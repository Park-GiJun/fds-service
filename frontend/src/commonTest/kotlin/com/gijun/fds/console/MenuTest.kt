package com.gijun.fds.console

import com.gijun.fds.console.nav.Menu
import com.gijun.fds.console.nav.MenuStatus
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MenuTest {
    @Test
    fun `메뉴 경로는 서로 겹치지 않는다`() {
        val paths = Menu.items.map { it.path }

        assertEquals(paths.size, paths.toSet().size)
    }

    @Test
    fun `경로 끝의 슬래시와 쿼리를 떼고 메뉴를 찾는다`() {
        assertEquals("연결 확인", Menu.find("/sim/connection/?tab=carry")?.label)
        assertEquals("대시보드", Menu.find("")?.label)
        assertNull(Menu.find("/nowhere"))
    }

    @Test
    fun `준비 중 메뉴는 마일스톤과 근거 문서를 갖는다`() {
        val planned = Menu.items.filter { it.status == MenuStatus.PLANNED }

        assertTrue(planned.isNotEmpty())
        planned.forEach {
            assertNotNull(it.milestone, it.path)
            assertNotNull(it.source, it.path)
        }
    }

    @Test
    fun `모든 메뉴는 그룹에 속한다`() {
        Menu.items.forEach { assertNotNull(Menu.groupOf(it), it.path) }
    }
}
