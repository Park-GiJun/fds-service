plugins {
    id("fds.kotlin")
    id("fds.testing")
    `java-library`
    `java-test-fixtures`
}

dependencies {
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

    compileOnly("org.springframework.boot:spring-boot-starter-webflux")
    compileOnly("org.springframework.boot:spring-boot-starter-kafka")
    compileOnly("org.postgresql:r2dbc-postgresql")
    compileOnly("tools.jackson.module:jackson-module-kotlin")
    compileOnly("io.micrometer:micrometer-tracing")
    compileOnly("io.micrometer:context-propagation")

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
