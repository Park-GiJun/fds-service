package com.gijun.fds.trafficbot.persona

/**
 * 봇 가상 사용자의 소비 유형 (SIM001 §3.1). 이름은 실행 명세(`PersonaSpecV1.persona`)에 그대로 나간다.
 *
 * @property configKey HOCON 키 (`sim.personas.<configKey>`, `sim.persona-mix.<configKey>`)
 */
enum class Persona(
    val configKey: String,
) {
    STUDENT("student"),
    OFFICE_WORKER("office-worker"),
    HIGH_SPENDER("high-spender"),
    SUBSCRIBER("subscriber"),
}
