pluginManagement {
    includeBuild("build-logic")
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = "fds-service"

include("libs:kernel")
include("libs:shared")
include("libs:contracts")

include("platform:api-gateway")

include("services:detection-service")
include("services:alert-service")

include("simulation:fake-pg")
include("simulation:traffic-bot")
