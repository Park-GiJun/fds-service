// M0 스파이크 S3: spring-kafka suspend 리스너 + MANUAL ack 의 키별 순서 · 재수신 · asyncAcks 확인.
// 결과를 M0 §8 과 ADR-0009 에 남긴 뒤 이 모듈은 지운다 (M0 DoD: 스파이크 코드는 M1 코드와 섞지 않는다).
plugins {
    id("fds.spring-service")
}

dependencies {
    implementation(project(":libs:shared"))
    implementation("org.springframework.boot:spring-boot-starter-kafka")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-reactor")
    runtimeOnly("org.postgresql:r2dbc-postgresql")
}
