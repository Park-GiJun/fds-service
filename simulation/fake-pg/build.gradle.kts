// fake-pg.  19320 / fds_fakepg  — 설계: SIM001 §2.4 · §6, M0 §10
plugins {
    id("fds.ktor-app")
}

application {
    mainClass.set("com.gijun.fds.fakepg.FakePgApplicationKt")
}

dependencies {
    implementation(project(":libs:contracts"))

    // DB: Exposed R2DBC 를 직접 쓴다. libs/shared 는 쓰지 않는다 (ADR-0002).
    implementation(libs.exposed.core)
    implementation(libs.exposed.r2dbc)
    implementation(libs.exposed.java.time)
    implementation(libs.r2dbc.postgresql)

    // Kafka: 순수 kafka-clients. 설정은 HOCON (ADR-0002).
    implementation(libs.kafka.clients)
    implementation(libs.jackson.module.kotlin)

    testImplementation(libs.embedded.postgres)
}
