// traffic-bot.  19322 (DB 없음)  — 설계: SIM001 §2 ~ §5
plugins {
    id("fds.ktor-app")
}

application {
    mainClass.set("com.gijun.fds.trafficbot.TrafficBotApplicationKt")
}

dependencies {
    implementation(project(":libs:contracts"))

    // fake-pg 결제 호출
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.cio)
    implementation(libs.ktor.client.content.negotiation)

    // 정답·실행 명세 발행: 순수 kafka-clients (ADR-0002)
    implementation(libs.kafka.clients)
    implementation(libs.jackson.module.kotlin)

    // fake-pg 응답을 흉내 낸다 (지연 · 503 · 402)
    testImplementation(libs.ktor.client.mock)
}
