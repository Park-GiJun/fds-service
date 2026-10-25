plugins {
    id("fds.ktor-app")
}

application {
    mainClass.set("com.gijun.fds.fakepg.FakePgApplicationKt")
}

dependencies {
    implementation(project(":libs:contracts"))

    implementation(libs.exposed.core)
    implementation(libs.exposed.r2dbc)
    implementation(libs.exposed.java.time)
    implementation(libs.r2dbc.postgresql)
    implementation(libs.r2dbc.pool)

    implementation(libs.kafka.clients)

    testImplementation(libs.embedded.postgres)
}

tasks.withType<Test>().configureEach {
    systemProperty("fds.migrations", rootProject.file("infra/db/fake-pg").absolutePath)
    systemProperty("fds.contract-snapshots", rootProject.file("libs/contracts/src/test/resources/snapshots").absolutePath)
}
