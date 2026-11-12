# ADR 목록

| # | 제목 | 상태 |
|---|---|---|
| [0001](0001-baseline-stack.md) | 기본 스택: Kotlin 2.3 + Spring Boot 4.1 + Spring Cloud 2025.1, JDK 25 | Accepted |
| [0002](0002-ktor-for-simulation.md) | Ktor는 시뮬레이션 영역(traffic-bot, fake-pg)에만 사용. 콘솔은 React SPA (2026-10-20 개정) | Superseded by 0013 (콘솔 개정은 유효) |
| [0003](0003-sync-inter-service-client.md) | OpenFeign 미사용. 쓰기는 Kafka, 읽기만 HTTP Interface | Accepted (주소 찾기는 0014로 개정) |
| [0004](0004-async-post-auth-detection.md) | Phase 1은 승인 후 비동기 탐지 | Accepted |
| [0005](0005-profile-ownership.md) | 지출 프로필은 detection-service가 소유하고 userId 파티션으로 직렬 처리 | Accepted |
| [0006](0006-persistence-exposed-r2dbc.md) | 영속성: Exposed DSL(R2DBC), lab-server 패턴 승계 | Accepted |
| [0007](0007-event-schema-format.md) | 이벤트 직렬화: String + JSON envelope | Accepted |
| [0008](0008-homeserver-infra.md) | 홈서버 공유 인프라 사용 규칙 (포트 193xx, prefix, Pinpoint 첫 도입) | Accepted (Pinpoint 항목은 0018로 대체) |
| [0009](0009-kafka-client.md) | Kafka 클라이언트: spring-kafka, Reactor Kafka 미사용 (lab-server와 동일) | Accepted |
| [0010](0010-redis-client.md) | Redis 접근: Redisson (+ Caffeine 로컬 캐시), Lua 스크립트 미사용 | Accepted |
| [0011](0011-commutative-profile-update.md) | 지출 프로필 갱신은 snapshot 비의존 멱등 명령으로만 (레이블 반영 경로 동시성, pending 정본은 evaluation) | Accepted |
| [0012](0012-rule-set-version.md) | 룰셋 버전은 사람이 올리고 대장(`rule_set`)이 해시로 검증 | Accepted |
| [0013](0013-spring-hexagonal-for-simulation.md) | 시뮬레이션 앱(fake-pg, traffic-bot)도 Spring Boot + 헥사고날, FDS 바깥 경계는 유지 | Accepted (0016으로 복귀, 모듈 구성은 0019로 개정) |
| [0014](0014-no-service-discovery.md) | 서비스 디스커버리(Eureka) 미사용, 서비스 주소는 고정 URL(`fds.services.<svc>.url`) | Accepted |
| [0015](0015-rust-for-simulation.md) | 시뮬레이션 앱(fake-pg, traffic-bot)을 Rust로, 동작 설계와 FDS 바깥 경계는 유지 | Superseded by 0016 |
| [0016](0016-back-to-spring-for-simulation.md) | 시뮬레이션 앱을 다시 Spring Boot + 헥사고날로 (ADR-0013 복귀), `26fbf19` 코드로 복원 | Accepted |
| [0017](0017-no-config-server.md) | Config Server와 Spring Cloud Bus 미사용, 설정은 앱 yml + env, 공통 설정은 `libs/shared` | Accepted |
| [0018](0018-grafana-observability.md) | Pinpoint 미사용, lab-server Grafana 스택(Loki 로그 · Tempo trace), Micrometer Tracing + OTLP | Accepted |
| [0019](0019-single-module-per-app.md) | 서비스 · 시뮬레이션 앱은 Gradle 모듈 하나, domain은 패키지 + Konsist, `fds.domain` 미사용 | Accepted |
| [0020](0020-in-repo-console-frontend.md) | 콘솔 프론트엔드를 이 저장소 `frontend/`에 둔다 (Kotlin/JS + Compose HTML, 별도 Gradle 빌드, `lab-server` FDS 탭 미사용) | Accepted |

템플릿: 맥락 → 결정 → 대안 → 결과(트레이드오프)
