// 순수 Kotlin. Spring · Exposed · Kafka · Jackson 이 컴파일 클래스패스에 들어오면 빌드가 실패한다 (fds.domain).
plugins {
    id("fds.domain")
}

dependencies {
    implementation(project(":libs:contracts"))
}
