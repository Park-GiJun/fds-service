plugins {
    id("fds.spring-service")
}

dependencies {
    implementation(project(":libs:shared"))
    implementation("org.springframework.boot:spring-boot-starter-kafka")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-reactor")
    runtimeOnly("org.postgresql:r2dbc-postgresql")
}
