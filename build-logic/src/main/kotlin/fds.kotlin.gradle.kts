import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("org.jetbrains.kotlin.jvm")
    id("com.diffplug.spotless")
}

group = when {
    path.startsWith(":services:") -> "com.gijun.fds." + path.split(":")[2].removeSuffix("-service").replace("-", "")
    path.startsWith(":simulation:") -> "com.gijun.fds." + path.split(":")[2].replace("-", "")
    path.startsWith(":platform:") -> "com.gijun.fds." + name.replace("-", "")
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
