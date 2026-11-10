# FDS 아키텍처 개요

> 상태: Draft · 최종 수정: 2026-10-16

## 1. 목표와 범위

카드/간편결제 승인 거래를 실시간으로 받아 **사용자 개인의 평소 패턴에서 벗어난 거래**를 탐지하고 운영자에게 알린다.

- **Phase 1 (현재)**: 승인 *이후* 비동기 탐지 → 알림 (post-authorization). 거래를 막지 않는다.
- **Phase 2 (예정)**: 승인 *이전* 동기 스코어링 (pre-authorization, timeout budget + fail-open).

실제 결제사와 연동하지 않는다. 거래는 전부 **트래픽 봇이 만들고**, 봇이 **Fake PG**에 결제를 요청하면 PG가 승인 이벤트를 Kafka로 발행한다.
봇은 자기가 심은 이상 거래의 정답(ground truth)을 알고 있다. 그래서 탐지 품질(precision/recall)을 **정량적으로** 잴 수 있다.
이 프로젝트에서 가장 중요한 설계 포인트다.

## 2. 시스템 컨텍스트

```mermaid
flowchart LR
  DSC["Discord<br/>(봇 제어 명령, 첫 클라이언트)"]
  CON["봇 제어 화면<br/>(lab-server FDS 탭)"]

  subgraph SIM["시뮬레이션 영역 (MSA 외부 시스템 역할, Spring Boot)"]
    BOT["traffic-bot<br/>코루틴 + 스케줄러"]
    PG["fake-pg<br/>가짜 결제 승인 서버"]
  end

  subgraph FDS["FDS MSA (Spring Boot, WebFlux)"]
    GW["api-gateway"]
    DET["detection-service<br/>(프로필 소유)"]
    ALR["alert-service<br/>(케이스·알림)"]
  end

  subgraph HOME["홈서버 인프라"]
    K[("Kafka")]
    R[("Redis")]
    PGDB[("PostgreSQL")]
    PP["Grafana · Loki · Tempo<br/>(lab-server)"]
  end

  DSC -- "제어 명령 (봇이 여는 연결)" --> BOT
  CON -- "제어 API (경로 미결정, SIM001 §5.2)" --> BOT
  BOT -- "HTTP 결제 요청" --> PG
  BOT -. "sim.ground-truth.recorded.v1" .-> K
  PG -- "payment.transaction.authorized.v1" --> K
  K --> DET
  DET <--> R
  DET --> PGDB
  DET -- "fds.alert.raised.v1" --> K
  K --> ALR
  ALR --> PGDB
  ALR -- "NotificationPort" --> EXT["Slack / Discord / ...<br/>(adapter 미정)"]
  ALR -- "fds.alert-case.labeled.v1" --> K
  K --> DET
  OP(("운영자")) --> GW --> ALR
```

## 3. 서비스 목록

| 서비스 | 스택 | 책임 | 데이터 소유 |
|---|---|---|---|
| `api-gateway` | Spring Cloud Gateway (WebFlux) | 운영자 API 진입점, 라우팅 | - |
| `detection-service` | Spring Boot WebFlux + Coroutines | 거래 평가, **사용자 지출 프로필 소유**, 평가 이력 기록 | Redis(profile), PG `fds_detection` |
| `alert-service` | Spring Boot WebFlux + Coroutines | 알림 케이스 저장, 중복 억제, 발송, 운영자 피드백 | PG `fds_alert` |
| `fake-pg` | Spring Boot WebFlux + Coroutines (헥사고날, ADR-0013) | 결제 승인 흉내, 승인 이벤트 발행 | PG `fds_fakepg` |
| `traffic-bot` | Spring Boot WebFlux + Coroutines (헥사고날, ADR-0013) | 가상 사용자·거래 생성, 이상 시나리오 주입, 정답 발행 | 메모리 (DB 없음) |
| 봇 제어 화면 | `lab-server` FDS 탭 (Kotlin/JS) | 봇 제어 API의 클라이언트일 뿐이다. 이 저장소에 두지 않고 `lab-server`에서 개발 · 배포한다 ([SIM001 §5.2 · §5.4](../design/SIM001-traffic-simulation.md)) | 없음 |

서비스 디스커버리(Eureka)는 쓰지 않는다. 서비스 주소는 설정 `fds.services.<svc>.url`(compose 서비스 이름 + 포트)로 준다 ([ADR-0014](../adr/0014-no-service-discovery.md), 2026-10-29).

**경계 원칙**
- `fake-pg`와 `traffic-bot`은 "FDS 바깥 세상"이다. FDS 서비스는 이 둘을 HTTP로 호출하지 않고, Kafka 이벤트로만 받는다.
- **다른 서비스의 상태 변경은 Kafka로만 한다. 동기 HTTP는 조회에만 쓴다** ([ADR-0003](../adr/0003-sync-inter-service-client.md)). OpenFeign은 쓰지 않고, 조회가 필요하면 `@HttpExchange` + 고정 URL `WebClient`(`fds.services.<svc>.url`, [ADR-0014](../adr/0014-no-service-discovery.md))로 한다.
- Phase 1에는 서비스 간 동기 호출이 아예 없다. 알림에 필요한 컨텍스트(baseline snapshot)는 이벤트에 담아 보낸다.
- Database per service: 홈서버 PostgreSQL 하나에 **DB(또는 schema)와 계정을 서비스별로 나눈다**. 다른 서비스의 테이블은 읽지 않는다.

## 4. 기술 스택 (2026-10 기준)

| 영역 | 선택 | 비고 |
|---|---|---|
| 언어/런타임 | **Kotlin 2.3.x, JDK 25** | lab-server와 툴체인 통일. [ADR-0001](../adr/0001-baseline-stack.md) |
| 프레임워크 | **Spring Boot 4.1.x** | 4.2 GA가 2026-11 예정이라, 나오면 업그레이드 PR을 따로 연다 |
| Spring Cloud | **2025.1.x (Oakwood)** | Boot 4.1 호환. Paddington(2026.0)은 아직 milestone |
| Web | Spring WebFlux + Kotlin Coroutines | WebAdapter → port → handler → adapter까지 전부 `suspend fun` |
| 서비스 간 통신 | 쓰기: Kafka / 읽기: `@HttpExchange` | **OpenFeign 미사용**. [ADR-0003](../adr/0003-sync-inter-service-client.md) |
| 영속성 | **Exposed 1.5.x DSL** (`exposed-r2dbc`) | `TransactionPort`, 수동 SQL 마이그레이션. [ADR-0006](../adr/0006-persistence-exposed-r2dbc.md) |
| Kafka | `spring-kafka` (Reactor Kafka 미사용, lab-server와 동일) | 수동 ack, concurrency ≤ 파티션 수, 키 `userId`, String + JSON. [ADR-0007](../adr/0007-event-schema-format.md), [ADR-0009](../adr/0009-kafka-client.md) |
| 캐시/상태 | Redis: **Redisson** / 로컬: **Caffeine** | 프로필 저장소. Lua 미사용, `RBatch` 원자 모드로 갱신. Caffeine은 읽기 위주 데이터만. [ADR-0010](../adr/0010-redis-client.md) |
| 시뮬레이터 | Spring Boot 4.1 WebFlux + 헥사고날 | [ADR-0013](../adr/0013-spring-hexagonal-for-simulation.md), [ADR-0016](../adr/0016-back-to-spring-for-simulation.md) |
| 봇 제어 화면 | `lab-server` FDS 탭 (이 저장소 밖) | 봇 제어 API 클라이언트일 뿐이다. [SIM001 §5.4](../design/SIM001-traffic-simulation.md) |
| 디스커버리/설정 | **Config Server · 디스커버리 없음**: 앱 yml + env, 공통 설정은 `libs/shared`의 `fds-common.yml`, 고정 URL `fds.services.<svc>.url` | N100 메모리 예산 주의. [ADR-0008](../adr/0008-homeserver-infra.md), [ADR-0014](../adr/0014-no-service-discovery.md), [ADR-0017](../adr/0017-no-config-server.md) |
| 관측 | Micrometer Tracing(OTel bridge) + OTLP, 로그는 stdout JSON. 저장 · 화면은 lab-server Grafana · Loki · Tempo | Pinpoint 미사용. 코루틴 경계 trace 연속성은 S1에서 확인 (§7). [ADR-0018](../adr/0018-grafana-observability.md) |
| 테스트 | Kotest(+ property) / MockK, embedded-postgres, Testcontainers(Redis/Kafka), Konsist | JUnit Platform 위에서 실행. [컨벤션 §9](../conventions/code-convention.md) |
| 포매팅 | ktlint (`ktlint_official`, Spotless) + `.editorconfig` | [컨벤션 §1](../conventions/code-convention.md) |

**버전 제약.** 버전 값의 정본은 `gradle/libs.versions.toml`이다. 아래는 값만 보고는 알 수 없는, 올릴 때 지켜야 할 제약이다.

| 항목 | 제약 |
|---|---|
| Kotlin | 2.3 라인을 유지한다 (ADR-0001). Boot BOM 관리값과 맞춘다 |
| Gradle | KGP 공식 지원 범위 안에서 고른다. KGP 2.3.20~2.3.21은 Gradle 9.3.0까지라 9.3.x를 쓴다. JDK 25는 `gradle-daemon-jvm.properties`로 고정한다 |
| Exposed | 1.5.x (ADR-0006). 올리려면 ADR부터 고친다 |
| kotlinx-coroutines | Exposed가 Boot BOM보다 높은 버전을 요구한다. `fds.spring-service` 플러그인이 `kotlin-coroutines.version`을 덮어쓴다. 어긋나면 첫 쿼리에서 `NoSuchMethodError`가 난다 |
| Jackson 3 · r2dbc-postgresql · spring-kafka · Caffeine · Testcontainers | Boot BOM 값을 따른다. BOM 밖 모듈도 같은 값으로 맞춘다 |
| Redisson | starter 기본 의존이 `redisson-spring-data-41`인지 확인한다 (ADR-0010) |
| Kotest | runner · property · `kotest-extensions-spring`을 같은 버전으로 둔다 |
| JDA | 음성을 쓰지 않으므로 `club.minnced:opus-java`를 뺀다 |
| Spring Boot | 4.2 GA가 나오면 업그레이드 PR을 따로 연다 |

## 5. 서비스 내부 구조: Hexagonal

모든 Spring 서비스는 같은 레이아웃을 쓴다.

```
services/detection-service/
├── domain/        # Gradle 모듈. 순수 Kotlin. Spring·Exposed·Kafka 의존 금지
│   └── com.gijun.fds.detection.domain.<aggregate>/{model, vo, enums, service, exception}
└── app/           # Gradle 모듈. Spring Boot 앱
    └── com.gijun.fds.detection/
        ├── application/
        │   ├── dto/{command, query, result}
        │   ├── handler/          # UseCase 구현. TransactionPort 로 트랜잭션·멱등 경계를 정한다
        │   ├── port/inbound/     # UseCase 인터페이스 (EvaluateTransactionUseCase …)
        │   └── port/outbound/{persistence, message, cache, client}
        ├── infrastructure/
        │   ├── adapter/inbound/{web, message}
        │   ├── adapter/outbound/{persistence, message, cache, client}
        │   └── config/
        └── shared/               # 서비스 안 공통 (ErrorCode enum, GlobalExceptionHandler)
```

세부 네이밍과 코드 규칙은 [`docs/conventions/code-convention.md`](../conventions/code-convention.md)에 있다 (lab-server 컨벤션 승계).

- `domain`을 **별도 Gradle 모듈**로 떼면 Spring 의존이 컴파일 단계에서 막힌다. 패키지 규칙(adapter→application→domain 방향)은 **Konsist 테스트**로 강제한다.
- 공유 모듈은 셋이고, 섞지 않는다 (lab-server 규칙 승계 + domain 모듈 분리 때문에 kernel 추가).
  - `libs/contracts`: 토픽 이름 + 페이로드 + 여러 서비스가 같은 뜻으로 쓰는 값(`UserId`, `Money`). Spring/Kafka 의존 금지.
  - `libs/kernel`: 순수 Kotlin 예외 카테고리(`DomainException`, `ErrorCode`). domain 모듈이 shared 없이 서비스 예외를 상속하려고 분리했다 (2026-10-18).
  - `libs/shared`: 기술 공통 (`TransactionPort`, Exposed 헬퍼, `GlobalExceptionHandler`, Kafka 기반). 도메인 지식 금지. domain 모듈은 의존하지 않는다.
  - 무언가를 넣고 싶을 때는 "두 서비스 사이의 약속인가, 한 서비스의 사정인가"를 먼저 따진다.

### 저장소(monorepo) 레이아웃

```
fds-service/
├── build-logic/                 # convention plugins (kotlin, spring-service, domain, ktor-app, testing)
├── gradle/libs.versions.toml    # version catalog
├── platform/api-gateway
├── services/{detection-service, alert-service}/{domain, app}
├── simulation/{fake-pg, traffic-bot, quality-report}   # quality-report: 일회성 CLI (상주 서비스 아님)
├── libs/{kernel, shared, contracts}   # kernel: 예외 카테고리(순수) / shared: 기술 공통(TransactionPort …) / contracts: 토픽·페이로드·공유 값 타입
├── infra/{init-databases.sql, db/<service>/V*.sql, kafka/create-topics.sh, compose.yaml(로컬 개발 + 품질 실행)}
├── deploy/{docker-compose.yml, .env.example}
└── docs/
```

## 6. 메시징 규약

| 항목 | 규약 |
|---|---|
| 토픽 이름 | `<context>.<subject>.<event>.v<N>`, 예: `payment.transaction.authorized.v1` ([naming §5](../conventions/naming-convention.md#5-kafka)) |
| 키 | 사용자 단위 순서를 보장해야 하는 토픽은 **`userId`** |
| 직렬화 | JSON + envelope(`eventId`, `eventType`, `schemaVersion`, `occurredAt`, `producer`, `payload`). [ADR-0007](../adr/0007-event-schema-format.md) |
| 전달 보장 | at-least-once. 소비자가 **멱등 처리**한다 (eventId/txnId 기준) |
| Producer | `enable.idempotence=true`, `acks=all` |
| Consumer | 수동 커밋. 처리가 완전히 끝난 뒤에만 커밋한다 |
| 실패 처리 | 재시도(지수 백오프, 최대 N회) 후 `{topic}.DLT`. 인프라 장애(Redis 다운 등)는 DLT로 보내지 않고 **파티션 pause** |
| 시간 | 모든 시각은 UTC `Instant`(ISO-8601). 탐지 윈도우는 **이벤트 시간**(`approvedAt`) 기준 |
| 금액 | `Long` (KRW, 원 단위) + `currency`. 부동소수점 금지 |

> 홈서버 Kafka는 단일 브로커라 RF=1이고, 브로커 디스크가 유실되면 이벤트도 사라진다. 학습/개인 프로젝트로 감수하는 리스크다 ([ADR-0008](../adr/0008-homeserver-infra.md) 리스크).

## 7. 관측성

- **Trace** (2026-11-07, [ADR-0018](../adr/0018-grafana-observability.md)): Micrometer Tracing(OTel bridge)으로 span을 만들어 OTLP로 lab-server Alloy → Tempo에 보낸다. 전파는 W3C `traceparent`(HTTP는 `WebClient`, Kafka는 spring-kafka observation 헤더). WebFlux/coroutine 경계 연속성은 스파이크 S1, Kafka 전파는 S5에서 확정한다. Pinpoint는 쓰지 않는다.
- **로그**: stdout JSON 구조화 로그에 `traceId` · `spanId`와 도메인 MDC 키가 들어간다. lab-server Alloy가 컨테이너 로그를 Loki로 모은다. Grafana에서 로그의 `traceId`로 Tempo trace를 연다.
  - 리스크: Kotlin coroutine 컨텍스트 전환 구간에서 trace가 끊길 수 있다. Phase 1에서는 **`txnId`를 상관관계 키로** 쓰고 모든 로그에 MDC로 남겨 보완한다.
- **Metrics** (Actuator/Micrometer): consumer lag, 평가 지연(p50/p99), 룰별 hit 수, 알림 발송 성공/실패, DLT 유입 수.
- **품질 지표**: 봇 ground truth와 알림을 join해 precision / recall / 탐지 지연을 낸다 (F001 §9).

## 8. 보안·설정

- 실제 PII는 없다. 카드번호는 처음 만들 때부터 마스킹 값(`****-****-****-1234`)만 쓴다.
- 시크릿(DB 비밀번호, Redis 비밀번호, webhook URL)은 **환경변수 하나로 통일**한다: `deploy/.env`(미추적) → 컨테이너 env. yml에는 `${ENV_NAME}` 자리표시자만 두고, fallback 기본값을 두지 않는다 ([ADR-0008](../adr/0008-homeserver-infra.md)).
- 운영자 API는 Gateway 뒤에만 노출한다. 인증은 Phase 1에서 단순 토큰으로 하고, 이후 설계 과제로 남긴다.

## 9. 로드맵

| 마일스톤 | 내용 | 완료 기준 |
|---|---|---|
| M0 | 저장소 골격, build-logic, version catalog, **fake-pg(결제 승인 · 이벤트 발행, M1에서 앞당김)**, gateway 기동, tracing(OTLP) 연동 확인 | curl 결제 → 승인 이벤트가 토픽에 쌓임. gateway가 고정 URL로 라우팅하고, Grafana(Tempo)에 trace가 보이며 Loki에서 같은 `traceId`로 로그가 묶임 |
| M1 | traffic-bot · 제어 API · Discord 제어 → `lab-server` FDS 탭 연결 ([SIM001](../design/SIM001-traffic-simulation.md)) | 봇이 90일 따라잡기 후 실시간으로 전환하며 `payment.transaction.authorized.v1`이 쌓임. 같은 seed면 같은 거래열 |
| M2 | detection-service: 프로필 + R-AMT-001 | 주입한 SPIKE 시나리오가 `fds.alert.raised.v1`로 나옴 |
| M3 | alert-service: 케이스 저장 + 중복 억제 + NotificationPort(Logging adapter) | 알림 1건 = 케이스 1건 (재처리해도 중복 없음) |
| M4 | R-AMT-002(robust z), cold-start, 품질 리포트 | 시나리오별 precision/recall 리포트 |
| M5 | 운영자 피드백 루프, 룰 hot-reload, 부하 테스트 | 피드백이 baseline에 반영됨, 목표 TPS 통과 |
