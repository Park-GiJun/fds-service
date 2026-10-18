pluginManagement {
    // convention plugins (fds.kotlin · fds.spring-service · fds.domain · fds.ktor-app · fds.testing)
    includeBuild("build-logic")
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

rootProject.name = "fds-service"

// ── 공유 라이브러리 (실행 불가) ──
include("libs:kernel") // 순수 Kotlin 예외 카테고리(DomainException · ErrorCode). domain 모듈이 의존하는 유일한 공유 모듈(contracts 제외)
include("libs:shared") // 기술 공통: TransactionPort · Exposed 헬퍼 · GlobalExceptionHandler · Kafka 기반. 도메인 지식 금지
include("libs:contracts") // 서비스 간 약속: FdsTopics · envelope · 페이로드 · ContractJson. Spring·Kafka·R2DBC 금지

// ── 플랫폼 ──
include("platform:discovery-server") // Eureka.  19300
include("platform:config-server") // 설정 중앙화, 룰 임계값 배포.  19301
include("platform:api-gateway") // 운영자 API 진입점.  19302

// ── FDS 도메인 서비스 (DB-per-service · 상태 변경은 Kafka 로만) ──
include("services:detection-service:domain", "services:detection-service:app") // 거래 평가, 지출 프로필 소유.  19310 / fds_detection
include("services:alert-service:domain", "services:alert-service:app") // 알림 케이스, 발송(outbox), 레이블.  19312 / fds_alert

// ── 시뮬레이션 (FDS 바깥 시스템, Ktor, contracts 에만 의존) ──
include("simulation:fake-pg") // 가짜 결제 승인, 승인 이벤트 발행.  19320 / fds_fakepg
include("simulation:traffic-bot") // 가상 사용자·거래·시나리오·정답.  19322
// simulation:quality-report 는 M4 에서 추가한다 (SIM001 §7)

// ── 스파이크 (M0 §6, 결과 기록 후 삭제) ──
include("spike:kafka-listener") // S3: spring-kafka suspend 리스너 + MANUAL ack
