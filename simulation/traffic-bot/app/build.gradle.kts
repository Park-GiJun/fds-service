plugins {
    id("fds.spring-service")
}

dependencies {
    implementation(project(":simulation:traffic-bot:domain"))
    implementation(project(":libs:contracts"))
    implementation(project(":libs:shared"))

    implementation("org.springframework.boot:spring-boot-starter-webflux")
    implementation("tools.jackson.module:jackson-module-kotlin")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-reactor")
    implementation(libs.jda) {
        exclude(module = "opus-java")
    }
}
