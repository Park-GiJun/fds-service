// fake-pg.  19320 / fds_fakepg  — 설계: SIM001 §2.4 · §6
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
    implementation(libs.r2dbc.pool)

    // Kafka: 순수 kafka-clients. 설정은 HOCON (ADR-0002).
    implementation(libs.kafka.clients)

    testImplementation(libs.embedded.postgres)
}

tasks.withType<Test>().configureEach {
    // 테스트 DB 에 사람이 적용하는 것과 같은 마이그레이션을 쓴다 (ADR-0006).
    systemProperty("fds.migrations", rootProject.file("infra/db/fake-pg").absolutePath)
    // 발행 JSON 을 contracts 가 고정한 스냅샷과 비교한다. 복사본을 두면 계약이 바뀌어도 모른다 (ADR-0007).
    systemProperty("fds.contract-snapshots", rootProject.file("libs/contracts/src/test/resources/snapshots").absolutePath)
}
