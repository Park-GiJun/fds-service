// detection-service.  19310 / fds_detection
plugins {
    id("fds.spring-service")
}

dependencies {
    implementation(project(":services:detection-service:domain"))
    implementation(project(":libs:shared"))
    implementation(project(":libs:contracts"))

    implementation("org.springframework.boot:spring-boot-starter-webflux")
    implementation("org.springframework.boot:spring-boot-starter-kafka")
    implementation("org.springframework.cloud:spring-cloud-starter-netflix-eureka-client")
    implementation("org.springframework.cloud:spring-cloud-starter-config")
    implementation("org.springframework.cloud:spring-cloud-starter-bus-kafka")
    implementation("tools.jackson.module:jackson-module-kotlin")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-reactor")

    // 지출 프로필 (ADR-0010). Caffeine 은 룰셋 스냅샷 같은 읽기 위주 로컬 캐시에만 쓴다.
    implementation(libs.redisson.spring.boot.starter)
    implementation("com.github.ben-manes.caffeine:caffeine")

    // DB 드라이버는 이것 하나뿐이다. JDBC · 마이그레이션 라이브러리 · spring-data-r2dbc 를 넣지 않는다 (ADR-0006).
    runtimeOnly("org.postgresql:r2dbc-postgresql")

    testImplementation(testFixtures(project(":libs:shared")))
}
