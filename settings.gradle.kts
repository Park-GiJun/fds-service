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

include("platform:discovery-server")
include("platform:config-server")
include("platform:api-gateway")

include("services:detection-service:domain", "services:detection-service:app")
include("services:alert-service:domain", "services:alert-service:app")

include("simulation:fake-pg")
include("simulation:traffic-bot")

include("spike:kafka-listener")
