plugins {
    `kotlin-dsl`
}

// Gradle 9.3 에 내장된 Kotlin(kotlin-dsl)은 JVM 24 바이트코드까지만 낸다. 데몬은 JDK 25 라 Java 쪽 기본값이 25 가 되어
// "Inconsistent JVM Target" 경고가 난다. 빌드 로직만 24 로 맞춘다 (프로젝트 모듈은 fds.kotlin 이 25 로 고정).
tasks.withType<JavaCompile>().configureEach {
    options.release.set(24)
}

dependencies {
    // convention plugin 안에서 id 로 적용할 플러그인들. 버전은 catalog 가 정한다.
    implementation(libs.kotlin.gradle.plugin)
    implementation(libs.kotlin.allopen)
    implementation(libs.spring.boot.gradle.plugin)
    implementation(libs.spring.dependency.management.plugin)
    implementation(libs.spotless.plugin.gradle)
}
