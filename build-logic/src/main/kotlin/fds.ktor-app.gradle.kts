// 시뮬레이션 앱(fake-pg, traffic-bot)의 기반: Ktor server + Jackson 3 + logback.
// FDS 바깥 시스템이라 libs/shared 에 의존하지 않는다 (ADR-0002). 계약은 libs/contracts 로만 공유한다.
plugins {
    id("fds.kotlin")
    id("fds.testing")
    application
}

dependencies {
    "implementation"(platform(catalogLibrary("ktor-bom")))
    "implementation"(platform(catalogLibrary("kotlinx-coroutines-bom")))
    "implementation"(catalogLibrary("ktor-server-core"))
    "implementation"(catalogLibrary("ktor-server-netty"))
    "implementation"(catalogLibrary("ktor-server-content-negotiation"))
    "implementation"(catalogLibrary("ktor-server-status-pages"))
    "implementation"(catalogLibrary("ktor-serialization-jackson3"))
    "implementation"(catalogLibrary("kotlin-logging"))
    "implementation"(catalogLibrary("ktor-server-call-logging"))
    "runtimeOnly"(catalogLibrary("logback-classic"))

    "testImplementation"(catalogLibrary("ktor-server-test-host"))
}
