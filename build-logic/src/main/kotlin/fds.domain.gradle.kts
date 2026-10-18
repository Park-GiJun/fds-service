// 도메인 모듈: 순수 Kotlin. Spring · Exposed · Kafka · Jackson 이 컴파일 클래스패스에 들어오면 빌드를 실패시킨다
// (code-convention §3.1, CLAUDE.md 리뷰 체크리스트 5). import 를 막는 것이 목적이라 compileClasspath 만 본다.
// contracts 가 런타임에 Jackson 을 끌고 오는 것은 허용한다 (contracts 는 Jackson 을 implementation 으로만 쓴다).
plugins {
    id("fds.kotlin")
    id("fds.testing")
}

val forbiddenGroups =
    listOf(
        "org.springframework",
        "org.jetbrains.exposed",
        "org.apache.kafka",
        "tools.jackson",
        "com.fasterxml.jackson",
    )

// configuration cache: 실행 시점에 project 를 참조하지 않도록 미리 꺼내 둔다.
val modulePath = path

configurations
    .matching { it.name == "compileClasspath" }
    .configureEach {
        incoming.afterResolve {
            val leaked =
                resolutionResult.allComponents
                    .mapNotNull { it.moduleVersion }
                    .filter { module -> forbiddenGroups.any { module.group.startsWith(it) } }
            if (leaked.isNotEmpty()) {
                throw GradleException(
                    "domain 모듈 $modulePath 에 금지된 의존성이 있다: ${leaked.joinToString()} " +
                        "(code-convention §3.1: Spring·Exposed·Kafka·Jackson 금지)",
                )
            }
        }
    }
