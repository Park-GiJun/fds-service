package com.gijun.fds.console.nav

enum class MenuStatus {
    READY,
    PLANNED,
}

data class MenuItem(
    val path: String,
    val label: String,
    val summary: String,
    val status: MenuStatus = MenuStatus.READY,
    val milestone: String? = null,
    val source: String? = null,
)

data class MenuGroup(
    val title: String,
    val items: List<MenuItem>,
)

object Menu {
    val groups: List<MenuGroup> =
        listOf(
            MenuGroup(
                title = "개요",
                items =
                    listOf(
                        MenuItem(path = "/", label = "대시보드", summary = "콘솔에서 할 수 있는 일과 연결 상태를 한눈에 봅니다."),
                    ),
            ),
            MenuGroup(
                title = "시뮬레이션",
                items =
                    listOf(
                        MenuItem(
                            path = "/sim/connection",
                            label = "연결 확인",
                            summary = "traffic-bot 과 fake-pg 까지 메시지를 보내 연결과 trace 전파를 확인합니다.",
                        ),
                        MenuItem(
                            path = "/sim/runs",
                            label = "실행 현황",
                            summary = "지금 도는 시나리오 실행의 상태 · 구간 · 진행을 봅니다.",
                        ),
                        MenuItem(
                            path = "/sim/scenarios",
                            label = "시나리오 실행",
                            summary = "시나리오를 골라 실행을 요청하고 대기열을 봅니다.",
                            status = MenuStatus.PLANNED,
                            milestone = "M1",
                            source = "SIM001 §5.6",
                        ),
                        MenuItem(
                            path = "/sim/payments",
                            label = "연결 확인 결제",
                            summary = "고정 사용자로 fake-pg 승인 1건을 보내 승인 · 발행을 확인합니다.",
                            status = MenuStatus.PLANNED,
                            milestone = "M0",
                            source = "SIM001 §5.5",
                        ),
                    ),
            ),
            MenuGroup(
                title = "탐지",
                items =
                    listOf(
                        MenuItem(
                            path = "/detection/evaluations",
                            label = "평가 내역",
                            summary = "거래별 판정 · 적중 룰 · baseline snapshot 을 조회합니다.",
                            status = MenuStatus.PLANNED,
                            milestone = "M2",
                            source = "F001 §6.2",
                        ),
                        MenuItem(
                            path = "/detection/rule-sets",
                            label = "룰셋",
                            summary = "적용 중인 룰셋 버전과 임계값을 봅니다.",
                            status = MenuStatus.PLANNED,
                            milestone = "M2",
                            source = "ADR-0012",
                        ),
                    ),
            ),
            MenuGroup(
                title = "알림",
                items =
                    listOf(
                        MenuItem(
                            path = "/alerts/cases",
                            label = "알림 케이스",
                            summary = "이상 거래 알림 케이스를 조회하고 병합된 알림을 봅니다.",
                            status = MenuStatus.PLANNED,
                            milestone = "M3",
                            source = "F001 §6.3",
                        ),
                        MenuItem(
                            path = "/alerts/labels",
                            label = "운영자 피드백",
                            summary = "케이스에 LEGIT · FRAUD 레이블을 달아 baseline 에 반영합니다.",
                            status = MenuStatus.PLANNED,
                            milestone = "M5",
                            source = "F001 §7.3",
                        ),
                    ),
            ),
            MenuGroup(
                title = "품질",
                items =
                    listOf(
                        MenuItem(
                            path = "/quality/reports",
                            label = "품질 리포트",
                            summary = "시나리오별 precision · recall 과 탐지 지연을 봅니다.",
                            status = MenuStatus.PLANNED,
                            milestone = "M4",
                            source = "SIM001 §7",
                        ),
                    ),
            ),
            MenuGroup(
                title = "시스템",
                items =
                    listOf(
                        MenuItem(path = "/system/design", label = "디자인 시스템", summary = "콘솔의 색 · 글자 · 컴포넌트 목록입니다."),
                    ),
            ),
        )

    val items: List<MenuItem> = groups.flatMap { it.items }

    fun find(path: String): MenuItem? = items.firstOrNull { it.path == normalize(path) }

    fun groupOf(item: MenuItem): MenuGroup? = groups.firstOrNull { item in it.items }

    fun normalize(path: String): String {
        val trimmed = path.substringBefore('?').substringBefore('#').trimEnd('/')
        return trimmed.ifEmpty { "/" }
    }
}
