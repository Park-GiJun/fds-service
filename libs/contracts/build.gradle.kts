// 서비스 간 약속만 둔다: FdsTopics · envelope · 페이로드 · 공유 값(UserId, TxnId, Money) · ContractJson.
// Spring · R2DBC · Kafka 의존 금지. Jackson 3 만 허용한다 (ADR-0007).
// Jackson 은 implementation 이다. domain 모듈의 컴파일 클래스패스로 새지 않게 하려는 것이다 (fds.domain 검사).
plugins {
    id("fds.kotlin")
    id("fds.testing")
    `java-library`
}

dependencies {
    implementation(libs.jackson.databind)
    implementation(libs.jackson.module.kotlin)
}
