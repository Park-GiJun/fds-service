// 테스트 도구: Kotest(+ property) · MockK · Konsist (code-convention §9).
plugins {
    id("fds.kotlin")
}

dependencies {
    "testImplementation"(catalogLibrary("kotest-runner-junit5"))
    "testImplementation"(catalogLibrary("kotest-assertions-core"))
    "testImplementation"(catalogLibrary("kotest-property"))
    "testImplementation"(catalogLibrary("mockk"))
    "testImplementation"(catalogLibrary("konsist"))
}
