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
