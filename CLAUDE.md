# CLAUDE.md

이 파일은 Claude Code(claude.ai/code)가 이 저장소에서 작업할 때 따르는 가이드다.

## 프로젝트 개요

**fds-service: 결제 이상거래 탐지 시스템(FDS) MSA.**
승인된 결제 거래를 Kafka로 받아 **사용자 개인의 평소 패턴**과 비교하고, 벗어난 거래를 운영자에게 알린다.
첫 기능은 "평소 최대 10만 원 쓰던 사람이 갑자기 100만 원"을 잡는 금액 이상 탐지(F001)다.
실제 결제사 연동은 없다. 거래는 전부 트래픽 봇이 만들고, Fake PG가 승인 이벤트를 발행한다.

**설계의 정본은 `docs/`다.** 이 파일은 설계 요약이 아니라 **코드를 만질 때 지킬 규칙**만 담는다.
규칙과 문서가 어긋나면 임의로 고르지 말고 사용자에게 묻는다.

| 문서 | 내용 |
|---|---|
| `docs/architecture/overview.md` | 서비스 경계, 기술 스택, 메시징 규약, 로드맵 |
| `docs/design/F001-amount-anomaly-detection.md` | 금액 이상 탐지: 룰, 데이터, 이벤트 계약, 장애 시 동작 |
| `docs/adr/` | 되돌리기 어려운 결정 (스택, 경계, 데이터 소유, 메시지 계약) |
| `docs/design/SIM001-traffic-simulation.md` | 시뮬레이션(봇·fake-pg): 가상 시계, 콜드스타트, 페르소나·시나리오 |
| `docs/plan/` | 마일스톤(목표 · DoD · 단계 순서)과 단계 파일(`M<n>/<NN>-*.md`, step by step 체크박스). **진행 상황은 여기에만 적는다** |
| **`docs/conventions/naming-convention.md`** | **네이밍 정본 + 도메인 용어집**: 코드, Gradle, DB, 토픽, Redis 키, API, 설정, 지표, ID 형식 |
| **`docs/conventions/code-convention.md`** | **코드 컨벤션 정본**: 포매팅(ktlint), 레이어별 규칙, 코루틴, 예외, 로깅, 테스트(Kotest) |

컨벤션과 인프라는 sibling 프로젝트 **`../lab-server`** 를 승계한다. 이 파일에 없는 코드 규칙은 lab-server `CLAUDE.md`를 따르되,
**도메인 지식(게임 규칙, SAGA 흐름)은 가져오지 않는다.**

- Kotlin 2.3 / JDK 25 / Spring Boot 4.1 / Spring Cloud 2025.1 (Gateway만. **Eureka와 Config Server는 쓰지 않는다**, ADR-0014 · ADR-0017)
- 웹 계층: **Spring WebFlux**. 코드는 Reactor 체인 대신 **코루틴(`suspend`)** 으로 쓴다
- 영속성: **Exposed DSL(R2DBC)** + PostgreSQL (홈서버 공유 인스턴스, DB-per-service)
- 메시징: **`spring-kafka`** (Reactor Kafka 미사용) · 캐시/상태: Redis(**Redisson**, Lua 미사용) + Caffeine(로컬) · 관측: **Micrometer Tracing(OTel) + lab-server Grafana 스택**(로그 Loki · trace Tempo, Pinpoint 미사용, ADR-0018)
- 시뮬레이션: **Spring Boot + 헥사고날** (`traffic-bot`, `fake-pg`, ADR-0013, ADR-0016)

## 누가 무엇을 만드는가

**코드는 사용자가 쓴다. Claude는 설계 보조, 문서화, 리뷰, 커밋 히스토리를 맡는다.**

- Claude는 **요청받지 않은 프로덕션 코드를 쓰지 않는다.** 설계 질문에 답하고, 인터페이스·스키마·이벤트 계약 수준까지 제안하고, 요청받으면 리뷰한다.
  설명에 필요한 짧은 스니펫은 괜찮다.
- 스캐폴드처럼 **명시적으로 맡긴 일**만 파일을 만든다 (`/new-service`).
- 커밋은 `/commit`으로 한다. Claude는 커밋을 위해 코드를 고치지 않는다. 문제를 발견하면 커밋을 멈추고 리뷰 코멘트로 보고한다.
- 설계를 바꾸는 결정이 나오면 **코드보다 문서(ADR / design)를 먼저** 고친다.

## 가장 중요한 규칙 1: 상태 변경은 메시지로

> **다른 서비스의 상태를 바꾸는 일은 예외 없이 Kafka 메시지로 한다. 동기 HTTP는 조회에만 쓴다.**
>
> - 다른 서비스에 HTTP POST/PATCH/DELETE를 보내는 코드는 **리뷰에서 반려된다.**
> - **OpenFeign은 쓰지 않는다.** 조회 클라이언트는 `@HttpExchange` 인터페이스(`suspend fun`)로 쓰고,
>   주소는 설정 `fds.services.<svc>.url`로 받아 `WebClient.Builder.baseUrl(...)`로 만든다(`@LoadBalanced`·`lb://` 미사용, ADR-0014). timeout은 반드시 명시한다 (ADR-0003).
> - F001에는 서비스 간 동기 호출이 없다. 필요한 컨텍스트는 이벤트에 snapshot으로 싣는다.

## 가장 중요한 규칙 2: 탐지 정합성 불변식 (F001)

이 불변식이 깨지면 **탐지가 조용히 실패한다.** 오류 없이 사기 거래가 정상으로 통과한다. 리뷰에서 가장 먼저 본다.

1. **평가 대상 거래가 자기 baseline을 오염시키면 안 된다.** 프로필 읽기 → 평가 → 갱신은 detection-service 한 곳에서,
   **`userId` 파티션 단위로 직렬** 처리한다 (ADR-0005). 다른 서비스에 프로필을 갱신하는 consumer를 만들지 않는다.
   detection 안의 레이블 반영 리스너는 동시에 돌 수 있으므로, **프로필 갱신 배치에는 snapshot에 의존하지 않는 멱등 명령만** 넣는다 (ADR-0011).
2. **처리 순서를 고정한다**: 멱등 체크 → 평가 → evaluation 기록 → 알림 발행(**ack 대기**) → 프로필 갱신 + processed 마킹(Redisson 원자 배치) → offset ack.
   프로필 갱신이 알림 발행보다 앞서면 "프로필은 반영됐는데 알림은 유실"되는 구간이 생긴다 (F001 §8).
3. **이상 판정된 거래는 baseline에서 뺀다** (PENDING). 운영자가 `LEGIT`으로 판정한 거래만 다시 넣는다.
4. **`alertId`는 결정적으로 만든다** (`txnId` + `ruleSetVersion`). 재처리로 생긴 중복은 alert-service의 UNIQUE 제약이 흡수한다.
5. **장애 시 fail-open하지 않는다.** Redis/DB가 죽으면 평가를 건너뛰지 말고 재시도하거나 컨테이너를 pause한다. 지연은 허용하지만 누락은 허용하지 않는다.
6. **판정 함수는 순수 함수다**: `evaluate(txn, profileSnapshot, ruleSet) → EvaluationModel`. I/O, 시계, 난수를 직접 부르지 않는다.
7. **FDS 서비스는 `sim.ground-truth.recorded.v1`을 절대 구독하지 않는다.** 정답이 새면 품질 측정이 무의미해진다. 읽는 것은 FDS 바깥의 `simulation/quality-report`뿐이다.

## Kafka 규칙 (spring-kafka)

- 토픽 이름은 `<context>.<subject>.<event>.v<N>`이고(naming §5) 상수는 `libs/contracts`의 `FdsTopics`에 있다. 계약 없이 리스너부터 만들지 않는다.
- 메시지 key와 value는 `String`, value는 JSON envelope(`eventId`, `eventType`, `schemaVersion`, `occurredAt`, `producer`, `payload`)다.
  호환 규칙: 필드 추가만 허용한다. 삭제나 의미 변경은 `v{N+1}` 토픽으로 한다 (ADR-0007).
- **직렬화·acks·idempotence 설정은 `libs/shared`의 `fds-common.yml` 한 곳에만 둔다** (`spring.config.import`로 읽는다, ADR-0017). 서비스 yml에는 group-id만 둔다.
  예외: 시뮬레이션 앱(fake-pg, traffic-bot)은 자기 `application.yml`에 두고, JSON은 contracts의 `ContractJson`으로 맞춘다 (ADR-0013).
- 파티션 키: 사용자 단위 순서가 필요한 토픽은 **`userId`**.
- **`AckMode.MANUAL`**: 처리가 완전히 끝난 뒤에만 `acknowledge()`를 부른다. auto-commit 금지.
- 리스너 `concurrency` ≤ 파티션 수. 리스너 안에서 레코드 처리를 **별도 코루틴으로 fire-and-forget 하지 않는다** (순서와 ack가 모두 깨진다).
- 레코드 오류는 `DefaultErrorHandler`(지수 백오프)로 재시도하고, 계속 실패하면 `{topic}.DLT`로 보낸다. **인프라 장애는 DLT로 보내지 않는다.**
- Producer는 `KafkaTemplate.send()`의 ack를 기다린 뒤에 다음 단계로 간다.
- **`@KafkaListener`를 `suspend fun`으로 쓰지 않는다** (M0 S3: 같은 파티션이 동시에 처리되어 키 순서가 깨졌다). 리스너는 일반 함수이고 메서드 안에만 `runBlocking(MDCContext()) { … }` 경계를 둔다. 그 경계를 application으로 내리지 않는다 (ADR-0009).
- 소비자는 **멱등**이어야 한다 (at-least-once). 멱등 기록은 도메인 변경과 같은 트랜잭션에 넣는다.
- DB 변경과 함께 나가야 하는 메시지(alert-service의 알림 발송 등)는 **outbox**에 같은 트랜잭션으로 적고 relay가 보낸다.

## 리액티브 스택에서 지키는 것 (lab-server 승계)

DB 접근은 **Exposed DSL 하나**로 한다. 리포지토리 인터페이스, 엔티티 클래스, `@Transactional`은 쓰지 않는다.

- **표 정의는 `object <Agg>Table : Table("표이름")`** 로 쓰고 `infrastructure/adapter/outbound/persistence/<aggregate>/`에 둔다.
  `IdTable`과 `Entity`(DAO)는 쓰지 않는다. `toModel(row)`과 `assign(statement, model)`을 같은 곳에 둔다.
- **트랜잭션은 application 핸들러가 `TransactionPort`로 연다.** 명령은 `write { }`, 조회는 `read { }`.
  어댑터는 트랜잭션을 열지 않는다. **`@Transactional`은 붙여도 아무 효과가 없다.**
- Exposed 트랜잭션 재시도는 **1회로 고정**한다. 블록 안의 도메인 로직이 다시 실행되면 안 된다.
- 기동 시 DB 메타데이터를 미리 읽는다(`ExposedDatabases.connect()`). 그래서 DB가 없으면 부팅이 실패하는 것이 정상이다.
- Exposed가 요구하는 코루틴 버전이 Boot BOM보다 높다. 루트 빌드에서 `kotlin-coroutines.version`을 덮어쓴다.
  Exposed나 Boot를 올릴 때 같이 확인한다. 어긋나면 첫 쿼리에서 `NoSuchMethodError`가 난다.
- **서비스는 스키마를 올리지 않는다.** 마이그레이션은 `infra/db/<service>/V*.sql`이고 사람이 적용한다. 서비스에 JDBC 드라이버를 넣지 않는다 (`r2dbc-postgresql`만).
- 표 정의와 쿼리는 **진짜 PostgreSQL로 테스트한다** (embedded-postgres, `TestDatabase.migrated("<service>")`). 표를 만들면 왕복 테스트 `<Agg>TableTest`를 쓴다.
- 제약 위반은 에러 메시지를 파싱하지 않고 `ConstraintViolations.nameOf(e)`로 제약 이름을 꺼내서 판별한다.
- enum은 `VARCHAR` + `enumerationByName`으로 저장한다. PostgreSQL enum 타입은 쓰지 않는다.
- Jackson은 **3**(`tools.jackson.*`)이다.

## 도메인 값 규칙

- **금액은 `Long`(KRW 원 단위) + `currency`** 로 다룬다. `Double`/`Float` 금지. 통계(ln, median, MAD)는 계산할 때만 `Double`로 바꾼다.
- **시각은 UTC `Instant`.** 탐지 윈도우는 처리 시각이 아니라 **이벤트 시각(`approvedAt`)** 기준이다.
- 도메인이 "현재 시각"이 필요하면 `Clock`을 주입받는다. `Instant.now()`를 도메인에서 직접 부르지 않는다.
- 룰 임계값은 코드에 상수로 박지 않는다. detection `application.yml`의 `fds.rules.*`에서 받고, 모든 판정에 `ruleSetVersion`을 남긴다.
  버전(`fds.rules.version`)은 임계값을 바꾸는 PR에서 사람이 올리고, detection이 `rule_set` 대장과 해시로 대조해 버전 없는 변경을 거부한다 (ADR-0012).
  룰셋은 기동 때 한 번 적용하고, 바꾸려면 재배포한다 (ADR-0017).
- Redis 키는 `fds:<svc>:<entity>:{<id>}[:<part>]` 형식이다 (`{…}`는 hash tag라 같은 사용자 키가 같은 슬롯에 들어간다). 
- **Redis는 Redisson으로만 접근한다. Lua 스크립트는 쓰지 않는다** (ADR-0010). 여러 키를 함께 바꿀 때는 `RBatch` + `IN_MEMORY_ATOMIC`을 쓴다. 배치는 롤백되지 않으므로 명령은 전부 멱등이어야 하고, snapshot으로 계산한 값을 인자로 넣지 않는다 (ADR-0011). 사용자 단위 `RLock`은 쓰지 않는다.
- **Caffeine은 로컬 캐시 전용이다.** 지출 프로필, 멱등 이력, cooldown처럼 정합성이 필요한 상태에는 쓰지 않는다 (룰셋 스냅샷 같은 읽기 위주 데이터에만).
- **이름을 새로 지을 때는 먼저 `naming-convention.md` §1 용어집을 본다.** 용어집에 없는 개념이면 용어집에 먼저 추가한다 (예: 사용자는 `User`이고 `Customer`/`Member`는 쓰지 않는다).

## 공유 모듈 세 개: `kernel` · `shared` · `contracts`를 섞지 않는다

| 모듈 | 담는 것 | 담지 않는 것 |
|---|---|---|
| `libs/kernel` | **순수 Kotlin**: sealed `DomainException` 카테고리와 `ErrorCode`. domain 패키지가 의존해도 되는 유일한 공유 모듈(contracts 제외) | 어떤 라이브러리 의존도 (Spring·Exposed·Kafka·Jackson 전부 금지) |
| `libs/shared` | 기술 공통: `TransactionPort`, Exposed 헬퍼, `ConstraintViolations`, `GlobalExceptionHandler`, 공통 Kafka 기반(에러 핸들러, DLT, 토픽 검증), envelope `eventId`용 UUIDv7 생성기(`Clock` · `Random` 주입), testFixtures `TestDatabase`. Spring 기능은 자동 설정으로 붙는다 | 도메인 지식 일체. domain 패키지는 shared 에 의존하지 않는다 |
| `libs/contracts` | 서비스 간 **약속**: `FdsTopics`, envelope, 페이로드, 여러 서비스가 같은 뜻으로 쓰는 값(`UserId`, `TxnId`, `Money`), JSON 매퍼 설정 `ContractJson` (Jackson 의존은 허용) | Spring·R2DBC·Kafka 의존성, 한 서비스 안에서만 쓰는 값 |

무언가를 넣고 싶어지면 **"두 서비스 사이의 약속인가, 한 서비스의 사정인가"** 를 먼저 따진다.

### 예외: HTTP status는 카테고리가 정한다

- 서비스 예외는 `libs/kernel`의 sealed `DomainException` 카테고리(`Validation` 400, `Unauthorized` 401, `Forbidden` 403, `NotFound` 404,
  `Conflict` 409, `Unprocessable` 422, `Locked` 423, `Unavailable` 503) 중 하나를 상속한다. `RuntimeException`을 직접 상속하지 않는다.
  `Unprocessable`은 fake-pg의 같은 `Idempotency-Key` · 다른 본문(`IDEMPOTENCY_KEY_MISMATCH`)에 쓴다 (SIM001 §6.1).
- 에러코드 enum은 서비스마다 하나(`DetectionErrorCode`, `AlertErrorCode`)씩 두고, enum에 HTTP status를 넣지 않는다.

## 모노레포 구조

```
fds-service/
├─ build-logic/               convention plugins (fds.kotlin · fds.spring-service · fds.ktor-app · fds.testing)
├─ gradle/libs.versions.toml  버전은 여기 한 곳에서만 관리
├─ platform/                  api-gateway
├─ services/<svc>             Gradle 모듈 하나 (domain은 패키지, ADR-0019)
├─ simulation/                fake-pg · traffic-bot (Spring Boot, 모듈 하나) · quality-report (일회성 CLI)
├─ frontend/                  콘솔 (Kotlin/JS + Compose HTML, 별도 Gradle 빌드, ADR-0020)
├─ libs/                      kernel · shared · contracts
├─ infra/                     init-databases.sql · db/<svc>/V*.sql · kafka/create-topics.sh · compose.yaml(로컬 개발 + 품질 실행, SIM001 §7.5)
├─ deploy/                    docker-compose.yml · .env.example (실제 .env는 미추적)
├─ docs/                      설계 정본
└─ history/YYYYMMDD/          커밋 단위 작업 히스토리 (/commit이 작성)
```

### 모듈과 포트 (대역 193xx, ADR-0008)

| 모듈 | 포트 | DB | 역할 |
|---|---|---|---|
| `api-gateway` | 19302 | - | 운영자 API 진입점 |
| `detection-service` | 19310 | `fds_detection` + Redis | 거래 평가, **지출 프로필 소유** |
| `alert-service` | 19312 | `fds_alert` | 알림 케이스, 중복 억제, 발송(outbox), 운영자 피드백 |
| `fake-pg` | 19320 | `fds_fakepg` | 가짜 결제 승인, `payment.transaction.authorized.v1` 발행 |
| `traffic-bot` | 19322 | - | 가상 사용자·거래 생성, 이상 시나리오 주입, 정답 발행 |
| `quality-report` | - | - | 일회성 CLI. 정답과 `fds.alert.raised.v1`을 맞춰 품질 리포트 작성 (상주하지 않음, SIM001 §7) |
| `frontend` (콘솔) | 19330(개발 서버) | - | 봇 제어 · 운영자 화면. Kotlin/JS + Compose HTML, **별도 Gradle 빌드**(`frontend/gradlew`), 패키지 루트 `com.gijun.fds.console` (ADR-0020) |

- **서비스를 쉽게 늘리지 않는다.** N100 홈서버라 JVM 하나가 곧 메모리 예산이다. 새 기능은 먼저 기존 서비스 중 어디에 속하는지 본다.
- `fake-pg`와 `traffic-bot`은 **FDS 바깥 시스템**이다. FDS 서비스가 이 둘을 HTTP로 호출하지 않는다.
- 패키지 루트는 `com.gijun.fds.<svc>`다.

## 서비스 내부 구조 (헥사고날 + CQRS, lab-server 승계)

의존 방향은 항상 **바깥 → 안쪽**이다. domain과 application은 infrastructure를 모른다. 앱은 Gradle 모듈 하나이고 domain은 그 안의 패키지라, 방향은 **Konsist 테스트로 강제한다** (ADR-0019).

```
services/<svc>/   com.gijun.fds.<svc>/
├─ domain/                 <aggregate>/{model, vo, enums, service, exception}   ← 순수 Kotlin (stdlib · kernel · contracts만)
├─ shared/                 domain/exception/<Svc>ErrorCode.kt · infrastructure/config · web/common/GlobalExceptionHandler.kt
├─ application/            레이어 우선 · 평면 (도메인 폴더 없음)
│   ├─ dto/command/<Agg>Commands.kt · dto/query/<Agg>Queries.kt · dto/result/<Agg>Results.kt
│   ├─ handler/<Agg>CommandHandler.kt · <Agg>QueryHandler.kt
│   ├─ port/inbound/<Agg>CommandUseCases.kt · <Agg>QueryUseCases.kt
│   └─ port/outbound/{persistence, message, cache, client}/<Agg><Infra>Ports.kt
└─ infrastructure/adapter/
    ├─ inbound/web/<aggregate>/<Name>WebAdapter.kt + dto/<Agg>Dtos.kt
    ├─ inbound/message/         Kafka 리스너
    └─ outbound/{persistence/<aggregate>/(<Agg>Table · <Agg>PersistencePortAdapters), message, cache, client}
```

- 패키지 경로는 전부 **소문자 한 단어**다(복합어는 붙여 쓴다: `spendingprofile`). 애그리거트 디렉터리는 단수로 쓴다.
  포트와 어댑터의 방향 패키지는 **`inbound` / `outbound`** 로 쓴다. `in`은 Kotlin 키워드라 백틱이 필요해서 쓰지 않는다 (lab-server의 `in`/`out`과 다른 점).
- **REST 진입점은 `<이름>WebAdapter`** 다. HTTP를 벗겨 커맨드로 바꾸는 일만 하고 판단은 하지 않는다. `if`가 늘기 시작하면 그 로직은 application이나 domain의 것이다.
- **Kafka 리스너도 같다.** 메시지를 커맨드로 바꿔 UseCase를 부르는 일만 한다.
- **인바운드 포트는 1 UseCase = 1 메서드**다: `EvaluateTransactionUseCase.evaluateTransaction(command)`.
  한 핸들러가 command UseCase와 query UseCase를 함께 구현하지 않는다.
- **결과 DTO는 UseCase마다 하나**씩 두고, 이름은 `{동사}{명사}Result`다. 파일은 애그리거트별 묶음 `<Agg>Results.kt`에 둔다.
- 묶음 파일명은 복수형이다(`<Agg>Commands.kt`, `<Agg>Dtos.kt`, `<Agg>PersistencePorts.kt`). 서로 다른 애그리거트를 한 파일에 섞지 않는다.
- 아웃바운드 포트의 인프라 접미사는 고정이다: DB `Persistence`, Kafka `Message`, Redis `Cache`, HTTP `Client`.
- 응답 DTO는 도메인 모델을 그대로 직렬화하지 않는다. 매핑은 DTO companion의 `from()`, 요청 쪽은 `toCommand()` / `toQuery()`.
- **포트, 핸들러, WebAdapter는 전부 `suspend fun`** 이다. Kafka 리스너만 예외로 일반 함수 + `runBlocking` 경계다 (ADR-0009).
- application에서 Spring 어노테이션은 **핸들러의 `@Service` 하나만** 허용한다 (lab과 동일). `@Transactional`, `@Value` 등은 두지 않는다.
- 도메인 모델은 **`<Name>Model`** 접미사를 붙인다 (`SpendingProfileModel`). 계약 페이로드는 `<Event>V<N>`.
- 포매팅은 ktlint(`ktlint_official`)가 정한다. `./gradlew spotlessApply`. 세부 규칙은 `docs/conventions/code-convention.md`.
- **소스(`*.kt`, `*.kts`)에 주석을 쓰지 않는다.** KDoc·`TODO` 포함. 근거는 `docs/`에 적는다 (code-convention §10).

## 시뮬레이션 규칙 (`simulation/*`)

- 봇은 **자기가 심은 이상 거래의 정답**을 `sim.ground-truth.recorded.v1`에 발행한다. 시나리오 이름은 F001 §9 표를 따른다.
- **시뮬레이션 앱도 Spring Boot(WebFlux + 코루틴) + 헥사고날이다** (ADR-0013, ADR-0016). 모듈은 `simulation/<app>` 하나이고(ADR-0019), 패키지 구조·네이밍은 위 "서비스 내부 구조"를 그대로 따른다 (패키지 루트 `com.gijun.fds.fakepg` · `com.gijun.fds.trafficbot`).
- 설정은 앱의 `application.yml` + env다. **두 앱 모두 `libs/shared`를 쓰되 `fds-common.yml`은 import하지 않는다.** Kafka는 **spring-kafka**(발행 ack 대기), 봇 → fake-pg 호출은 **`@HttpExchange`(`suspend`) + timeout 명시 `WebClient`** 다 (ADR-0013, 2026-11-03). 봇 → fake-pg `POST`는 규칙 1의 대상이 아니다 (FDS 바깥 시스템끼리의 결제 요청 흉내).
- 봇의 금액 분포는 페르소나별 log-normal이다. 시나리오와 rate는 제어 API로 바꿀 수 있게 한다.
- **봇 제어의 첫 클라이언트는 Discord이고 봇 제어 화면은 그다음이다** (SIM001 §5.5, 2026-10-27). Discord 어댑터도 명령을 커맨드로 바꿔 UseCase를 부르는 일만 한다. 봇 토큰은 env `DISCORD_BOT_TOKEN`으로만 받고 로그에 남기지 않는다. 어댑터는 traffic-bot의 `infrastructure/adapter/inbound/discord`, 라이브러리는 JDA, 명령은 슬래시 명령이다 (ADR-0013).
- **봇 입력 경로는 콘솔 · Discord · Slack 셋이다** (`ControlClient`, SIM001 §5.6, 2026-10-30). 명령은 "시나리오 실행"(`run` · `status` · `cancel`)이고, 명령 하나가 따라잡기 후 끝나는 실행 하나다. 동시에 온 요청은 대기열에 쌓이며, 넣기·꺼내기·취소는 핸들러가 원자적으로 한다 (adapter가 판단하지 않는다). 실행 간 오염은 userId에 `runKey`(runId 끝 8자)를 넣어 막는다. FDS 쪽에 실행 표시를 보게 하지 않는다.
- **콘솔(`frontend/`)은 봇 제어 API의 클라이언트일 뿐이다** (ADR-0020). 상태를 갖지 않고, Kafka·fake-pg에 직접 붙지 않으며, 규칙(409 등)을 따로 판단하지 않는다. 봇에 CORS를 열지 않는다: 화면은 같은 출처의 `/api/sim/**`만 부르고 개발 서버 proxy · 콘솔 nginx가 봇으로 넘긴다. **콘솔은 `https://fds.gijun.net`으로 공개한다**: 호스트 nginx가 TLS를 끝내고 `127.0.0.1:19330`(콘솔 컨테이너)으로 통째로 넘긴다. 봇에는 인증이 없으므로 봇 포트는 호스트에 열지 않고, 콘솔 nginx가 `/api/sim/`에 요청 수 상한을 건다. **실행 제어 API(M1)를 콘솔에 붙이기 전에 인증을 정한다** (SIM001 §5.2). 화면이 하는 일은 전부 curl로도 할 수 있어야 한다 (SIM001 §5.4). 화면은 `styles.css` 토큰과 `ui/` 컴포넌트로만 만든다.
- 봇의 시간·난수는 seed를 줄 수 있게 만든다. 같은 seed면 같은 거래열이 나와야 품질 리포트를 재현할 수 있다.
- 콜드스타트는 **가상 시계 따라잡기**로 푼다: `T0 − 90일`에서 출발해 현재를 따라잡고(`CATCH_UP`) 실시간(`REALTIME`)으로 바뀐다. 가상 시계는 벽시계를 앞지르지 않는다 (`docs/design/SIM001-traffic-simulation.md`).
- Kafka 레코드 timestamp는 **발행 시각 그대로** 둔다. `approvedAt`을 넣으면 보존 7일 때문에 과거 거래가 바로 삭제 대상이 된다.
- FDS 코드에 시뮬레이션 전용 분기를 넣지 않는다. 따라잡기 구간의 지연 도착 metric은 정상이다.
- `fake-pg`는 승인 후 `payment.transaction.authorized.v1`을 발행한다(key = `userId`, idempotent producer). **발행 ack를 받은 뒤에 200을 돌려주고**, `Idempotency-Key`로 재시도를 같은 `txnId`로 묶는다. **fake-pg에는 장애 주입 토글을 두지 않는다.** 계약에 맞는 요청은 항상 승인하고, 인위적으로 실패시키지 않는다. 503은 발행 실패 같은 실제 장애일 때만 돌려준다. 이상 상황은 봇이 시나리오로 만들고, 중복·순서 뒤바뀜 같은 소비자 견고성은 FDS 통합 테스트에서 레코드를 직접 넣어 확인한다 (SIM001 §6.2).
- 봇은 승인 응답을 받은 뒤 정답을 발행하고, 실행을 시작할 때 실행 명세를 `sim.run.started.v1`에 남긴다. 이상 시나리오는 seed로 만든 계획대로 주입한다 (SIM001 §4·§5).

## 인프라 (홈서버 공유, ADR-0008)

- 공유 인프라: `infra-postgres`(pg16, 5432), `infra-redis`(redis 8, 호스트 6380, requirepass), `infra-kafka`(4.4.0 단일 브로커, 내부 `kafka:9092`, 호스트 `:9094`). 네트워크는 `infra-net`(external) + `fds-net`.
- 격리: DB는 `fds_*`, Redis는 `fds:` prefix, 토픽은 `payment.*` / `fds.*` / `sim.*`.
- Redis는 `infra-redis`만 쓴다 (다른 Redis 인스턴스에 붙지 않는다).
- **Kafka 브로커는 토픽 자동 생성이 켜져 있고 기본 파티션이 1이다.** 토픽 생성 스크립트를 앱보다 먼저 실행하고, 앱은 기동할 때 토픽의 파티션 수를 검증한다. **파티션 수는 나중에 늘리지 않는다.** 늘리면 키→파티션 매핑이 바뀌어 사용자 순서가 깨진다. 바꿔야 하면 `v{N+1}` 토픽으로 옮긴다. RF는 1이다.
- Postgres에는 `postgres` 롤이 없다. DB·롤 생성 스크립트는 admin superuser(`DB_ADMIN_USER`)로 실행한다. **앱은 전용 롤 `fds_app`으로만 접속한다** (superuser로 붙지 않는다).
- **관측 인프라(Grafana · Loki · Tempo · Alloy)는 lab-server가 소유한다** (ADR-0018). 이 저장소는 띄우지 않고, 수집 설정을 바꿀 일은 lab-server에서 한다.
  - 로그는 stdout JSON(Boot structured logging)으로만 찍는다. Alloy가 컨테이너 로그를 Loki로 보낸다. 앱에 Loki appender를 넣지 않는다.
  - trace는 Micrometer Tracing(OTel bridge) → OTLP(env `OTLP_TRACING_ENDPOINT`, 기본값 없음). 전파는 W3C `traceparent`이고, HTTP는 Boot의 `WebClient.Builder`, Kafka는 spring-kafka observation이 싣는다. Discord 같은 비 HTTP 입구는 inbound adapter가 observation을 열고 `TraceIds.coroutineContextOf(observation)`(`libs/shared`) 안에서 UseCase를 부르고 로그를 찍는다. 그래야 WebClient에 `traceparent`가 붙고 로그 MDC에 `traceId`가 남는다. HTTP suspend 핸들러는 Spring이 이어 주므로 따로 하지 않는다. application · domain은 tracing API를 모른다.
  - 관측이 죽어도 요청 · 탐지는 멈추지 않는다 (불변식 5는 탐지 데이터 경로에만 해당).
- 호스트 IP와 계정명을 저장소에 커밋하지 않는다 (`.env`에만 둔다).
- **DB URL 환경변수는 서비스별로 따로 둔다** (`DETECTION_DB`, `ALERT_DB` …). 하나로 합치면 조인하고 싶어지고, 그러면 경계가 무너진다.
- 토픽은 `infra/kafka/create-topics.sh`로 **명시적으로 만든다.** 자동 생성에 기대지 않는다.
- 시크릿은 환경변수로 통일한다: `.env` / `deploy/.env`(미추적). fallback 기본값을 두지 않는다. 값이 없으면 부팅 실패가 정상이다. webhook URL을 커밋하지 않는다.
- 호스트에 노출하는 포트는 gateway와 콘솔뿐이다. 콘솔은 `127.0.0.1:19330`에만 열고 호스트 nginx(`fds.gijun.net`, 정본 `deploy/nginx/fds.gijun.net.conf`)가 넘긴다. 서비스마다 `mem_limit`을 지정한다.

## 리뷰 체크리스트 (Claude가 리뷰할 때)

코드 스타일·네이밍은 `docs/conventions/code-convention.md`를 근거로 지적한다. 아래는 그보다 우선하는 설계 위반 항목이다.


1. 다른 서비스에 쓰기 HTTP 호출이 있는가 → 반려
2. F001 정합성 불변식 1~7을 위반하는가 (특히 처리 순서, ack 시점, fire-and-forget)
3. Kafka 소비자가 멱등인가, 멱등 기록이 도메인 변경과 같은 트랜잭션인가
4. `@Transactional`, JDBC, 마이그레이션 라이브러리, Reactor Kafka, OpenFeign이 들어왔는가
5. domain 패키지가 Spring/Exposed/Kafka/Jackson · `libs/shared` · 같은 앱의 `application`/`infrastructure`/`shared`(`shared/domain/exception` 제외)를 import하는가, 금액에 부동소수점을 쓰는가, `Instant.now()`를 직접 부르는가
6. `contracts`에 한 서비스 사정이 들어갔는가, `shared`에 도메인 지식이 들어갔는가
7. 이벤트 계약에서 필드 삭제나 의미 변경이 있는가 (→ 새 버전 토픽)
8. 시크릿, webhook URL, 실제 PII가 들어갔는가

## 문서 규칙

- 되돌리기 어려운 결정(스택, 경계, 데이터 소유권, 메시지 계약)은 `docs/adr/`에 ADR로 남긴다. 상태는 `Proposed → Accepted → Superseded/Deprecated`.
- 기능 설계는 `docs/design/F{번호}-{slug}.md`, 마일스톤 계획은 `docs/plan/M<n>-<slug>.md`(목표 · DoD · 단계 순서)와 단계 파일 `docs/plan/M<n>/<NN>-<slug>.md`(step by step 체크박스)에 둔다.
- **설계 문서(design · ADR 본문 · conventions · overview)는 완성형으로 둔다.** 정해진 최종 모습만 적고 "(날짜) 추가함" · "아직 구현 전" 같은 진행 메모를 넣지 않는다. 진행 상황은 단계 파일에만 적고, 단계를 끝내면 그 파일의 체크만 고친다. 결정 이력은 ADR · git · `history/`에 있다.
- 룰 임계값을 바꾸는 PR에는 품질 리포트(시나리오별 precision/recall)의 before/after를 첨부한다.
