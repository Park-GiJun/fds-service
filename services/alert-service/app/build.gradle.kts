// alert-service.  19312 / fds_alert
plugins {
    id("fds.spring-service")
}

dependencies {
    implementation(project(":services:alert-service:domain"))
    implementation(project(":libs:shared"))
    implementation(project(":libs:contracts"))

    implementation("org.springframework.boot:spring-boot-starter-webflux")
    implementation("org.springframework.boot:spring-boot-starter-kafka")
    implementation("org.springframework.cloud:spring-cloud-starter-netflix-eureka-client")
    implementation("org.springframework.cloud:spring-cloud-starter-config")
    implementation("org.springframework.cloud:spring-cloud-starter-bus-kafka")
    implementation("tools.jackson.module:jackson-module-kotlin")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-reactor")

    // DB 드라이버는 이것 하나뿐이다. JDBC · 마이그레이션 라이브러리 · spring-data-r2dbc 를 넣지 않는다 (ADR-0006).
    runtimeOnly("org.postgresql:r2dbc-postgresql")

    testImplementation(testFixtures(project(":libs:shared")))
}
