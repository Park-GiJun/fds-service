import io.spring.gradle.dependencymanagement.dsl.DependencyManagementExtension
import org.springframework.boot.gradle.tasks.bundling.BootJar

// Spring Boot 앱의 기반: Boot + Spring Cloud BOM + 코루틴 버전 override + 공통 의존성.
// 웹 스택(webflux / Eureka 서버의 servlet)과 Eureka·Config client 는 모듈마다 다르므로 각 모듈 build 에서 고른다.
plugins {
    id("fds.kotlin")
    id("fds.testing")
    id("org.jetbrains.kotlin.plugin.spring")
    id("org.springframework.boot")
    id("io.spring.dependency-management")
}

configure<DependencyManagementExtension> {
    imports {
        mavenBom("org.springframework.cloud:spring-cloud-dependencies:${catalogVersion("springCloud")}")
    }
}

// Exposed 가 코루틴 1.11 API 를 부른다. Boot BOM(1.10.2)을 그대로 두면 첫 쿼리에서 NoSuchMethodError 가 난다 (ADR-0006).
extra["kotlin-coroutines.version"] = catalogVersion("kotlinxCoroutines")

dependencies {
    "implementation"("org.springframework.boot:spring-boot-starter-actuator")
    "implementation"("org.jetbrains.kotlin:kotlin-reflect")
    "implementation"(catalogLibrary("kotlin-logging"))

    "testImplementation"("org.springframework.boot:spring-boot-starter-test")
    "testImplementation"(catalogLibrary("kotest-extensions-spring"))
}

// naming §3: bootJar 이름은 모듈 이름. 서비스는 `<svc>/app` 구조라 부모 디렉터리 이름을 쓴다.
val moduleName = if (project.name == "app") requireNotNull(project.parent).name else project.name
tasks.named<BootJar>("bootJar") {
    archiveFileName.set("$moduleName.jar")
}
tasks.named<Jar>("jar") {
    enabled = false
}
