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

    implementation(libs.redisson.spring.boot.starter)
    implementation("com.github.ben-manes.caffeine:caffeine")

    runtimeOnly("org.postgresql:r2dbc-postgresql")

    testImplementation(testFixtures(project(":libs:shared")))
}
