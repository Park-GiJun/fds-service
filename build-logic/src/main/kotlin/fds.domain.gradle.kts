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
