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
