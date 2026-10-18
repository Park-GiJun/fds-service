// 기술 공통: TransactionPort · Exposed 헬퍼 · ConstraintViolations · GlobalExceptionHandler · Kafka 기반 · testFixtures TestDatabase. (예외 카테고리는 libs/kernel)
// 도메인 지식 금지. FDS Spring 서비스만 쓴다 (시뮬레이션 앱은 쓰지 않는다, ADR-0002).
// Spring 쪽 기능은 자동 설정(META-INF/spring/...AutoConfiguration.imports)으로 서비스에 붙는다.
plugins {
    id("fds.kotlin")
    id("fds.testing")
    `java-library`
    `java-test-fixtures`
}

dependencies {
    // Spring 이 붙지 않는 라이브러리 모듈이라 BOM 을 Gradle platform 으로 받는다.
    // 코루틴 BOM(1.11.0)이 Boot BOM(1.10.2)보다 높아서 Exposed 가 요구하는 버전이 선택된다.
    api(platform(libs.spring.boot.dependencies))
    api(platform(libs.kotlinx.coroutines.bom))

    api(project(":libs:kernel"))
    api(libs.exposed.core)
    api(libs.exposed.r2dbc)
    api(libs.exposed.json)
    api(libs.exposed.java.time)
    api("org.jetbrains.kotlinx:kotlinx-coroutines-reactor")
    implementation("io.r2dbc:r2dbc-pool")
    implementation(libs.kotlin.logging)

    // 쓰는 서비스가 런타임에 제공한다.
    compileOnly("org.springframework.boot:spring-boot-starter-webflux")
    compileOnly("org.springframework.boot:spring-boot-starter-kafka")
    compileOnly("org.postgresql:r2dbc-postgresql")
    compileOnly("tools.jackson.module:jackson-module-kotlin")

    testImplementation("org.springframework.boot:spring-boot-starter-webflux")
    testImplementation("org.springframework.boot:spring-boot-starter-kafka")
    testImplementation("org.springframework.boot:spring-boot-starter-test")
    testImplementation("tools.jackson.module:jackson-module-kotlin")
    testImplementation("org.postgresql:r2dbc-postgresql")

    testFixturesApi(platform(libs.spring.boot.dependencies))
    testFixturesApi(platform(libs.kotlinx.coroutines.bom))
    testFixturesApi(libs.embedded.postgres)
    testFixturesApi(libs.exposed.r2dbc)
    testFixturesImplementation("io.r2dbc:r2dbc-pool")
    testFixturesImplementation("org.postgresql:r2dbc-postgresql")
}
