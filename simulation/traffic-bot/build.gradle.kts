plugins {
    id("fds.ktor-app")
}

application {
    mainClass.set("com.gijun.fds.trafficbot.TrafficBotApplicationKt")
}

dependencies {
    implementation(project(":libs:contracts"))

    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.client.content.negotiation)

    implementation(libs.kafka.clients)
    implementation(libs.jackson.module.kotlin)
}
