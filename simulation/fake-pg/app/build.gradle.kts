plugins {
    id("fds.spring-service")
}

dependencies {
    implementation(project(":simulation:fake-pg:domain"))
    implementation(project(":libs:contracts"))
    implementation(project(":libs:shared"))

    implementation("org.springframework.boot:spring-boot-starter-webflux")
    implementation("org.springframework.boot:spring-boot-starter-kafka")
    implementation("org.springframework.boot:spring-boot-starter-opentelemetry")
    implementation("tools.jackson.module:jackson-module-kotlin")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-reactor")

    runtimeOnly("org.postgresql:r2dbc-postgresql")

    testImplementation(testFixtures(project(":libs:shared")))
    testImplementation(testFixtures(project(":simulation:fake-pg:domain")))
}
