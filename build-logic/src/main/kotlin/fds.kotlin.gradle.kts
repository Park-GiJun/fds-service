import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// 모든 Kotlin 모듈의 기반: JDK 25 툴체인, 컴파일 옵션, ktlint, JUnit Platform.
plugins {
    id("org.jetbrains.kotlin.jvm")
    id("com.diffplug.spotless")
}

// naming §3: group 을 서비스마다 다르게 둔다. 서비스마다 `domain`·`app` 이라는 같은 이름의 프로젝트가 있어서
// group 까지 같으면 Gradle 이 서로 다른 모듈을 같은 좌표로 본다.
group = when {
    path.startsWith(":services:") -> "com.gijun.fds." + path.split(":")[2].removeSuffix("-service").replace("-", "")
    path.startsWith(":simulation:") || path.startsWith(":platform:") -> "com.gijun.fds." + name.replace("-", "")
    else -> "com.gijun.fds"
}
version = "0.0.1-SNAPSHOT"

kotlin {
    jvmToolchain(25)
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_25)
        freeCompilerArgs.add("-Xjsr305=strict")
    }
}

tasks.withType<JavaCompile>().configureEach {
    options.release.set(25)
}

tasks.withType<Test>().configureEach {
    useJUnitPlatform()
}

// code-convention §1: ktlint_official. 세부 규칙은 루트 .editorconfig 가 정한다. `check` 가 spotlessCheck 를 포함한다.
spotless {
    kotlin {
        target("src/**/*.kt")
        ktlint(catalogVersion("ktlint"))
    }
    kotlinGradle {
        target("*.gradle.kts")
        ktlint(catalogVersion("ktlint"))
    }
}
