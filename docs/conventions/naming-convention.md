# 네이밍 컨벤션

> 상태: Accepted · 2026-10-16 · 짝 문서: [code-convention.md](code-convention.md)

FDS에서 이름이 붙는 모든 것(코드, DB, 토픽, Redis 키, API, 설정, 지표, 배포 산출물)의 **이름 짓는 규칙의 정본**이다.
이름 하나가 여러 계층에 걸쳐 나타나므로(같은 "평가"가 클래스 · 표 · 토픽 · 지표에 모두 나온다) **§1 용어집을 먼저 정하고, 나머지는 거기서 파생한다.**
새 개념이 생기면 코드보다 먼저 §1에 한 줄을 추가한다.

---

## 1. 도메인 용어집 (Ubiquitous Language)

| 한국어 | 영어 / 코드 식별자 | 뜻 | 쓰지 않는 말 |
|---|---|---|---|
| 사용자 | **User** · `userId` | 결제한 사람 | Customer, Member, Account, Player |
| 거래 | **Transaction** · `txnId` | 승인된 결제 1건 | Payment(PG 쪽 행위를 말할 때만), Order |
| 승인 | **Authorized** | PG가 결제를 승인한 사건 | Approved (필드 `approvedAt`만 예외 — 시각 이름) |
| 가맹점 | **Merchant** · `merchantId`, `mcc` | 결제가 일어난 곳 | Store, Shop |
| 금액 | **Amount** (`Money` = amount + currency) | 원 단위 정수 | Price, Cost, Value |
| 지출 프로필 | **SpendingProfile** | 사용자의 baseline 표본 저장소 (detection 소유) | UserProfile, History |
| 기준선 | **Baseline** · `BaselineSnapshot` | 프로필에서 계산한 통계 한 시점 (`n`, `max`, `medLn` …) | Stats, Average |
| 기준선 포함 상태 | **BaselineState** `INCLUDED` / `PENDING` / `EXCLUDED` | 거래가 baseline에 들어가는지 | - |
| 평가 | **Evaluation** | 거래 1건을 룰로 판정한 기록 (모든 거래에 1개) | Detection, Check, Analysis |
| 판정 | **Decision** `PASS` / `ALERT` / `SKIPPED_<사유>` | 평가 결과 | Result, Verdict |
| 룰 | **Rule** · `ruleId` (`R-AMT-001`) | 판정 조건 하나 | Policy, Filter |
| 룰셋 | **RuleSet** | 한 버전의 임계값 묶음 (버전 + 값, 불변). 레코드 하나는 룰셋 하나로 평가한다 | RuleConfig, Thresholds |
| 룰셋 버전 | **RuleSetVersion** · `ruleSetVersion` | 임계값 묶음의 버전 | ConfigVersion |
| 룰셋 대장 | `rule_set` 표 | 버전 → 임계값 원본·해시 기록 (ADR-0012) | RuleHistory |
| 적중 | **Hit** · `hitRules` | 룰 조건이 성립함 | Match, Trigger |
| 대표 룰 | **PrimaryRule** · `primaryRuleId` | 적중 룰 중 우선순위가 가장 높은 하나. 케이스 병합 키 | MainRule, TopRule |
| 심각도 | **Severity** `LOW` / `MEDIUM` / `HIGH` | 알림의 무게 | Level, Priority, Risk |
| 알림 | **Alert** · `alertId` | 이상 판정 1건에 대한 사건 (detection이 발행) | Warning, Detection |
| 알림 케이스 | **AlertCase** · `caseId` | 같은 사용자 · 같은 대표 룰의 알림을 cooldown 안에서 묶은 운영 단위 (alert 소유) | Ticket, Incident |
| 발송 | **Notification** | 케이스를 외부 채널로 내보내는 일 | Message, Push |
| 레이블 | **Label** `FRAUD` / `LEGIT` | 운영자가 케이스에 붙인 정답 | Feedback(이벤트 이름 외), Verdict |
| 레이블 부여 | **Labeled** | 운영자가 레이블을 붙인 사건 | Feedback |
| 시나리오 | **Scenario** | 봇이 거래를 만드는 패턴 (`SPIKE_10X` …) | Case, Pattern |
| 시뮬레이션 시계 | **SimulationClock** | 봇이 거래 시각을 정하는 가상 시계 (SIM001 §2) | VirtualTime, FakeClock |
| 시뮬레이션 구간 | **SimulationPhase** `CATCH_UP` / `REALTIME` | 과거를 따라잡는 구간 / 벽시계와 같은 구간 | Warmup, Backfill |
| 시뮬레이션 실행 | **Run** · `runId` | 봇 실행 1회 (seed · 명세 · 정답이 묶이는 단위) | Session, Batch |
| 실행 키 | **runKey** | userId에 넣는 실행 구분자. runId 끝 8자 (SIM001 §5.6) | RunPrefix, Namespace |
| 실행 요청 | **RunRequest** · `requestId` | 제어 클라이언트가 보낸 시나리오 실행 요청 1건. 대기열에 들어가고, 꺼내지면 실행(Run)이 된다 (SIM001 §5.6) | Job, Task |
| 실행 대기열 | **RunQueue** | 실행 요청 FIFO. 메모리에만 둔다 (SIM001 §5.6) | JobQueue, Backlog |
| 제어 클라이언트 | **ControlClient** `CONSOLE` / `DISCORD` / `SLACK` | 봇에 명령을 보내는 경로 (SIM001 §5.5) | Channel(결제 채널과 혼동), Source |
| 연결 확인 결제 | **SmokePayment** | 봇 → fake-pg 승인 1건을 손으로 보내 연결을 확인하는 임시 기능. 고정 사용자 `u_smoke_000001`, 정답 없음. 시나리오 실행이 생기면 지운다 (SIM001 §5.5) | TestPayment, DummyPayment |
| 페르소나 | **Persona** | 봇 가상 사용자의 소비 유형 | Profile(지출 프로필과 혼동) |
| 자격 | **Eligibility** · `EligibilityRule` | 개인 baseline을 쓸 수 있는 조건 (`n ≥ 10` ∧ `spanDays ≥ 7`, F001 §5.2). 봇은 같은 값으로 자기 이력을 판단한다 | Qualification, Ready |
| 채널 | **Channel** `ONLINE` / `OFFLINE` | 결제가 일어난 경로 | Medium, Source |
| 사용자 집단 | **UserCohort** `REGULAR` / `NEW_JOINER` / `DRIFT` | 봇 사용자의 등장 방식 · 시나리오 대상 구분 (SIM001 §4.1) | Group, Segment |
| 사용자 거래열 | **UserTraffic** | 봇이 사용자 한 명의 다음 거래(시각 · 금액 · 시나리오)를 정하는 상태 (SIM001 §8.1) | UserStream, UserSchedule |
| 정답 | **GroundTruth** | 봇이 심은 이상 여부 | Answer, Label(운영자 레이블과 혼동) |
| 실행 상태 | **RunStatus** `RUNNING` / `COMPLETED` / `STOPPED` / `FAILED` | 실행이 도는 중 / 끝까지 마침(`stopAfterCatchUp`) / 정지 요청으로 멈춤 / 오류로 멈춤. 구간(`SimulationPhase`)과 따로 둔다 (SIM001 §5.1) | RunState, Phase(구간과 혼동) |
| 주입 | **Injection** | 봇이 시나리오 거래를 계획된 가상 시각(또는 실시간 즉석 요청)에 넣는 일 (SIM001 §4.1) | Attack, Fault(장애 주입과 혼동) |
| 주입 계획 | **InjectionPlan** | 실행 시작 때 seed로 만든 "어떤 사용자 · 어떤 가상 시각 · 어떤 시나리오" 목록 | Schedule, Script |
| 결제 원장 | **PaymentLedger** · `PaymentLedgerEntry` · `PaymentLedgerEntryType` · `PaymentLedgerState` · `PaymentLedgerDecision` | fake-pg의 append-only 결제 기록(`payment_ledger`). `PaymentLedgerEntry` = 기록 한 줄, `PaymentLedgerEntryType` = `AUTHORIZED` / `PUBLISHED`, `PaymentLedgerState` = 같은 `Idempotency-Key` 기록들로 계산한 현재 상태, `PaymentLedgerDecision` = 그 상태와 새 요청으로 정한 다음 동작(`AlreadyPublished` / `RetryPublish` / `NewAuthorization` / `KeyMismatch`). 모델 클래스는 `PaymentLedgerEntryModel` · `PaymentLedgerStateModel`이다 (SIM001 §6.1) | PaymentHistory, PaymentLog, 접두사 없는 `LedgerEntry` · `EntryType` · `LedgerState` · `LedgerDecision`(탐지 `Decision`과 혼동) |
| 승인 이력 | **ApprovalHistory** · `ApprovalRecord` | 봇이 사용자별로 들고 있는 자기 승인 기록(`ApprovalRecord` = 시각 + 금액). 자격(`n`, `spanDays`)과 최근 90일 최대치를 여기서 계산한다. `SPIKE_10X` · `COLD_LARGE`는 넣지 않는다 (SIM001 §4.1) | SpendingProfile(detection 소유와 혼동), History |

**축약 규칙**: 축약은 `txn`(Transaction) 하나만 허용하고, 식별자(`TxnId`, `txnId`, `txn_id`)에서만 쓴다. 클래스나 개념 이름은 풀어 쓴다(`TransactionModel`). 그 밖의 축약(`amt`, `eval`, `cfg`, `usr`)은 쓰지 않는다. 단 룰 ID의 카테고리 코드(§11)는 예외다.

## 2. 코드 (Kotlin)

### 2.1 패키지

- 루트: `com.gijun.fds.<svc>`. `<svc>`는 `detection`, `alert`, `fakepg`, `trafficbot`, `qualityreport`이고 공유 모듈은 `com.gijun.fds.kernel`, `com.gijun.fds.shared`, `com.gijun.fds.contracts`다. 플랫폼 앱은 모듈 이름에서 하이픈을 뺀다: `com.gijun.fds.apigateway`.
- 패키지 경로는 전부 **소문자 한 단어**다. 복합어는 붙여 쓴다(`spendingprofile`, `alertcase`). 애그리거트 디렉터리는 **단수**로 쓴다.
- 방향 패키지는 **`inbound` / `outbound`** 다 (`in`/`out` 금지 — Kotlin 키워드라 백틱이 필요하다).

### 2.2 클래스 · 파일

| 대상 | 클래스 이름 | 파일 | 위치 |
|---|---|---|---|
| 도메인 모델 | `<Name>Model` (`SpendingProfileModel`, `EvaluationModel`, `AlertCaseModel`) | 클래스당 1파일 | `domain/<agg>/model/` |
| 값 객체 | 용어집 이름 그대로 (`Money`, `RuleSetVersion`, `BaselineSnapshot`) | 클래스당 1파일 | `domain/<agg>/vo/` (서비스 간 공유는 `contracts/vo/`) |
| enum | 용어집 이름 (`Severity`, `Decision`, `BaselineState`) | 클래스당 1파일 | `domain/<agg>/enums/` |
| 도메인 서비스 | 동작·개념 이름 (`AmountAnomalyEvaluator`, `BaselineCalculator`) | 클래스당 1파일 | `domain/<agg>/service/` |
| 도메인 예외 | `<What>Exception` | **애그리거트별 묶음** `<Agg>Exceptions.kt` | `domain/<agg>/exception/` |
| 에러코드 | `<Svc>ErrorCode` enum (서비스당 1개) | `<Svc>ErrorCode.kt` | `shared/domain/exception/` |
| 서비스 예외 | `<What>Exception` (kernel 카테고리 상속, `<Svc>ErrorCode`를 쓰는 예외) | **서비스별 묶음** `<Svc>Exceptions.kt` (`FakePgExceptions.kt`) | `shared/domain/exception/` |
| 커맨드 / 쿼리 | `<동사><명사>Command` / `…Query` | 묶음 `<Agg>Commands.kt` / `<Agg>Queries.kt` | `application/dto/command`, `…/query` |
| 결과 | `<동사><명사>Result` (**UseCase마다 하나**) | 묶음 `<Agg>Results.kt` | `application/dto/result/` |
| 인바운드 포트 | `<동사><명사>UseCase` | 묶음 `<Agg>CommandUseCases.kt` / `<Agg>QueryUseCases.kt` | `application/port/inbound/` |
| 핸들러 | `<Agg>CommandHandler` / `<Agg>QueryHandler` | 클래스당 1파일 | `application/handler/` |
| 아웃바운드 포트 | `<Agg><Command\|Query><Infra>Port` (`SpendingProfileCommandCachePort`) | 묶음 `<Agg><Infra>Ports.kt` | `application/port/outbound/<infra>/` |
| 포트 구현 | `<Agg><Command\|Query><Infra>Adapter` | 묶음 `<Agg><Infra>PortAdapters.kt` | `infrastructure/adapter/outbound/<infra>/…` |
| 표 정의 | `<Table>Table` (`object`, 표 이름의 PascalCase) | 클래스당 1파일 | `…/outbound/persistence/<agg>/` |
| REST 진입점 | `<Name>WebAdapter` (`Controller` 금지) | 클래스당 1파일 | `…/inbound/web/<agg>/` |
| 요청 / 응답 DTO | `<동사><명사>Request` / `<명사>Response` | 묶음 `<Agg>Dtos.kt` | `…/inbound/web/<agg>/dto/` |
| Kafka 리스너 | `<Subject><Event>Listener` (`TransactionAuthorizedListener`) | 클래스당 1파일 | `…/inbound/message/` |
| HTTP 조회 클라이언트 | `<Target>HttpClient` (`@HttpExchange` 인터페이스) | 클래스당 1파일 | `…/outbound/client/` |
| 설정 바인딩 | `<Topic>Properties` (`AmountRuleProperties`) | 클래스당 1파일 | `infrastructure/config/` |
| 스프링 설정 | `<Topic>Config` | 클래스당 1파일 | `infrastructure/config/` |
| 계약 페이로드 | `<Subject><Event>V<N>` (`TransactionAuthorizedV1`, §5 토픽과 1:1) | 이벤트당 1파일 | `libs/contracts/.../message/` |
| 토픽 상수 | `FdsTopics.<SUBJECT>_<EVENT>_V<N>` (`TRANSACTION_AUTHORIZED_V1`) | `FdsTopics.kt` | `libs/contracts/` |
| 테스트 | `<대상>Test` / 픽스처 `<Model>Fixtures` | | 대상과 같은 패키지 |

- `<Infra>` 접미사는 고정이다: DB `Persistence`, Kafka `Message`, Redis `Cache`, HTTP `Client`.
- 묶음 파일명은 선언 개수와 상관없이 **복수형**이다. 서로 다른 애그리거트를 한 파일에 섞지 않는다.
- 금지 접미사: `Service`(도메인 서비스 클래스에), `Impl`, `Manager`, `Util`/`Utils`, `Helper`, `Processor`, `Dto`(단일 클래스명).

### 2.3 함수 · 변수

- 인바운드 포트는 **1 UseCase = 1 메서드**이고, 메서드 이름은 인터페이스 이름에서 `UseCase`를 뗀 camelCase다: `EvaluateTransactionUseCase.evaluateTransaction(command)`.
- 아웃바운드 포트 메서드 동사:

| 동사 | 의미 | 반환 |
|---|---|---|
| `find…` | 없을 수 있는 조회 | `T?` / `List<T>` |
| `get…` | 반드시 있어야 하는 조회 (없으면 예외) | `T` |
| `exists…` / `count…` | 존재·개수 | `Boolean` / `Long` |
| `save` | 새로 저장 | 생성된 id 또는 `Unit` |
| `update<필드>` | 특정 컬럼 갱신 | `Unit` |
| `apply<사건>` | 도메인 사건을 상태에 반영 (`applyEvaluation`) | `Unit` |
| `append…` | 추가 전용 기록 (outbox, 이력) | `Unit` |
| `publish<Event>` | 메시지 발행 (ack 대기) | `Unit` |
| `delete…` | 삭제 | `Unit` |

  `process`, `handle`, `do…`, `execute`, `manage`는 쓰지 않는다.
- Boolean은 `is` / `has` / `can`으로 시작한다. 컬렉션은 복수형이다. Map은 `<값>By<키>` (`amountsByTxnId`).
- 시각 변수는 `…At` (`approvedAt`, `detectedAt`), 기간은 `…Duration` 또는 단위를 붙인다 (`windowDays`, `cooldownMinutes`). 단위 없는 `timeout`, `window`는 쓰지 않는다.
- 상수는 `const val`만 `SCREAMING_SNAKE_CASE`다. 나머지 `val`은 camelCase.
- 약어도 단어처럼 쓴다: `TxnId`, `HttpClient`, `userId`, `KrwAmount` (`TXNId`, `HTTPClient` 금지).
- enum 상수는 `SCREAMING_SNAKE_CASE`이고, DB · JSON · 토픽 페이로드에도 **이름 그대로** 나간다 (§4, §7).

## 3. Gradle 모듈 · 산출물

| 대상 | 규칙 | 예 |
|---|---|---|
| 프로젝트 경로 | 디렉터리 그대로 | `:services:detection-service`, `:simulation:fake-pg` (앱마다 모듈 하나, ADR-0019) |
| `group` | **서비스마다 다르게** `com.gijun.fds.<svc>` (공유는 `com.gijun.fds`) | `com.gijun.fds.detection` |
| bootJar 이름 | `<module>` (`archiveBaseName`) | `detection-service.jar` |
| convention plugin id | `fds.<역할>` | `fds.kotlin`, `fds.spring-service`, `fds.ktor-app`, `fds.testing` |
| version catalog 키 | kebab-case, 라이브러리는 `<그룹>-<모듈>` | `exposed-r2dbc`, `kotest-property` |
| Gradle 밖 모듈 (npm) | 디렉터리 이름 = `package.json`의 `name`. Gradle `settings`에 넣지 않는다 | `simulation/sim-console` (`"name": "sim-console"`) |

> **왜 group을 서비스마다 나누나**: 산출물 좌표(`group:name`)가 서비스 단위로 읽히고, 이름이 같은 프로젝트가 생겨도 좌표가 겹치지 않는다.

## 4. 데이터베이스 (PostgreSQL)

| 대상 | 규칙 | 예 |
|---|---|---|
| database | `fds_<svc 짧은 이름>` | `fds_detection`, `fds_alert`, `fds_fakepg` |
| 롤 | `fds_app` (앱 전용) | |
| 표 | **단수** snake_case, 용어집 이름 | `evaluation`, `rule_set`, `alert_case`, `notification_outbox`, `event_outbox` |
| 컬럼 | snake_case. Kotlin 프로퍼티와 1:1 (`approvedAt` ↔ `approved_at`) | |
| 기본 키 | **`id BIGSERIAL`** (lab 규칙). 자연 키는 `UNIQUE`로 건다 | `id`, `uq_alert_alert_id` |
| 외부 식별자 | `<대상>_id` | `txn_id`, `user_id`, `case_id` |
| 시각 | `<동사 과거분사>_at` `TIMESTAMPTZ` | `approved_at`, `evaluated_at`, `created_at`, `modified_at` (`updated_at` 아님 — lab과 동일) |
| Boolean | `is_` / `has_` | `is_late_arrival` |
| 금액 | `amount BIGINT` + `currency CHAR(3)` | |
| enum | `VARCHAR(32)` + enum 이름 그대로 | `decision`, `severity`, `status` |
| 목록 / 구조 | `JSONB` (배열 타입 대신, lab과 동일) | `hit_rules JSONB` |
| 제약 | `pk_` 생략(인라인), `uq_<표>_<컬럼>`, `chk_<표>_<규칙>`, `fk_<표>_<참조표>` | `uq_alert_alert_id`, `chk_evaluation_amount_positive`, `fk_alert_alert_case` |
| 인덱스 | `idx_<표>_<컬럼…>` | `idx_evaluation_user_approved_at` |
| 마이그레이션 | `V<번호>__<snake_설명>.sql`, 서비스 디렉터리 안에서 번호 증가 | `infra/db/detection-service/V2__evaluation.sql` |

- **예외 — 파티션 표**: PostgreSQL은 파티션 표의 PK·UNIQUE에 **파티션 키를 반드시 포함**해야 한다. 그래서 파티션 표는 `PRIMARY KEY (<자연 키>, <파티션 키>)`로 두고 `id BIGSERIAL`을 생략한다 (예: `evaluation` = `(txn_id, approved_at)`). 같은 거래는 `approved_at`이 항상 같으므로 이 복합 키로도 멱등이 성립한다.
- 서비스 경계를 넘는 외래 키는 걸 수 없다 (DB가 다르다). 같은 DB 안에서만 `fk_`를 쓴다.

## 5. Kafka

| 대상 | 규칙 | 예 |
|---|---|---|
| 토픽 | **`<context>.<subject>.<event>.v<N>`** — 소문자, 세그먼트 안은 kebab-case, `event`는 과거분사 | 아래 표 |
| DLT | `<토픽>.DLT` (spring-kafka 기본 접미사) | `payment.transaction.authorized.v1.DLT` |
| `eventType` (envelope) | 토픽 이름에서 `.v<N>`을 뺀 것 | `payment.transaction.authorized` |
| `schemaVersion` | 정수 `N` (토픽의 `v<N>`과 같다) | `1` |
| 메시지 key | 파티션 키 값 그대로 (현재는 `userId`) | `u_000123` |
| consumer group | `<module>` (한 모듈이 같은 토픽을 용도별로 따로 소비할 때만 `<module>.<purpose>`) | `detection-service`, `alert-service` |
| 헤더 | `fds-<kebab>` (필요할 때만) | `fds-trace-txn-id` |

**토픽 목록 (F001)**

| 토픽 | context | 발행자 | 페이로드 클래스 |
|---|---|---|---|
| `payment.transaction.authorized.v1` | payment (FDS 바깥) | fake-pg | `TransactionAuthorizedV1` |
| `fds.alert.raised.v1` | fds | detection-service | `AlertRaisedV1` |
| `fds.alert-case.labeled.v1` | fds | alert-service | `AlertCaseLabeledV1` |
| `sim.ground-truth.recorded.v1` | sim (FDS 바깥) | traffic-bot | `GroundTruthRecordedV1` |
| `sim.run.started.v1` | sim (FDS 바깥) | traffic-bot | `RunStartedV1` |


- `context`는 **이벤트를 소유한 영역**이다: `payment`(외부 결제사), `fds`(우리), `sim`(시뮬레이터). 서비스 이름을 쓰지 않는다. 서비스를 쪼개거나 합쳐도 토픽 이름이 바뀌지 않게 하려는 것이다.
- 명령형 토픽(`…command`)은 만들지 않는다. FDS의 토픽은 전부 **이미 일어난 사실**이다.

## 6. Redis

- 형식: **`fds:<svc>:<entity>:{<id>}[:<part>]`**. `{…}`는 hash tag라서, 같은 사용자 키들이 같은 슬롯에 들어간다 (Redis Cluster에서 `MULTI/EXEC` 원자 배치가 성립하는 조건, ADR-0010).
- 세그먼트는 소문자 kebab-case다. 다른 프로젝트 키(`orderbook:*`, `lab:*`)와 겹치지 않게 첫 세그먼트는 항상 `fds`다.

| 키 | 타입 | 용도 |
|---|---|---|
| `fds:detection:profile:{<userId>}:amounts` | ZSET | baseline 포함 거래 |
| `fds:detection:profile:{<userId>}:pending` | HASH | 피드백 대기 거래 |
| `fds:detection:profile:{<userId>}:processed` | ZSET | 멱등 체크 |

- Caffeine 로컬 캐시 이름은 `<svc>.<entity>` (`detection.rule-set`)로 짓는다. Redis 키가 아니므로 `fds:` 접두어를 붙이지 않는다.

## 7. REST API · JSON

| 대상 | 규칙 | 예 |
|---|---|---|
| 경로 | `/api/<svc 짧은 이름>/<자원 복수형 kebab>` (lab과 동일) | `/api/alert/cases` |
| 하위 자원 / 행위 | 동사 대신 자원으로 표현 | `POST /api/alert/cases/{caseId}/labels` |
| 관리자 경로 | `/api/admin/<svc>/…` | `/api/admin/detection/rule-sets` |
| 경로 변수 · 쿼리 파라미터 | camelCase | `{caseId}`, `?status=OPEN&from=…` |
| JSON 필드 | camelCase, 시각은 ISO-8601 UTC 문자열, 금액은 정수 | `"approvedAt": "2026-10-16T05:12:33Z"` |
| enum 값 | 이름 그대로 (`"HIGH"`) | |
| 응답 봉투 | `ApiResponse<T>` (lab과 동일) | |

## 8. 설정 · 환경변수

| 대상 | 규칙 | 예 |
|---|---|---|
| 설정 키 | `fds.<area>.<kebab-key>` | `fds.rules.version`, `fds.rules.amount.max-ratio`, `fds.rules.amount.floor-krw`, `fds.kafka.topics.transaction-authorized` |
| 서비스 주소 | `fds.services.<svc>.url` (`<svc>`는 패키지 이름과 같다). 호출하는 앱의 yml에 둔다 (ADR-0014, ADR-0017) | `fds.services.alert.url: http://fds-alert-service:19312`, 로컬 프로필은 `http://localhost:19312` |
| 단위 | 키 이름에 붙인다 | `cooldown-minutes`, `window-days`, `floor-krw` |
| 환경변수 | `SCREAMING_SNAKE_CASE` | `DETECTION_DB`, `ALERT_DB`, `KAFKA_BOOTSTRAP_SERVERS`, `REDIS_PASSWORD`, `OTLP_TRACING_ENDPOINT`, `DB_ADMIN_USER` |
| 서비스 DB URL | `<SVC>_DB` (`host:port/database`만) | `DETECTION_DB=…:5432/fds_detection` |
| 공통 설정 파일 | `libs/shared`의 `fds-common.yml` (ADR-0017) | `spring.config.import: classpath:fds-common.yml` |

## 9. 관측성

| 대상 | 규칙 | 예 |
|---|---|---|
| metric 이름 | `fds.<subject>.<measure>` (Micrometer dot.case) | `fds.evaluation.duration`, `fds.rule.hits`, `fds.alert.raised`, `fds.notification.sent`, `fds.kafka.dlt.records`, `fds.rule-set.rejected` |
| metric 태그 | snake_case 키, 값 개수가 유한한 것만 | `rule_id=R-AMT-001`, `severity=HIGH`, `result=failure`, `channel=slack` |
| 금지 태그 | `userId`, `txnId`처럼 값 개수가 끝없는 것 | |
| MDC 키 | camelCase, 용어집 식별자 | `txnId`, `userId`, `eventId`, `alertId`, `caseId`, `idempotencyKey`(fake-pg, `Idempotency-Key` 헤더) |
| trace `service.name` | `spring.application.name` 그대로 (2026-11-07, ADR-0018). Pinpoint `applicationName`/`agentId` 규칙은 없앴다 | `detection-service`, `fake-pg`, `traffic-bot` |
| trace · 로그 상관 키 | `traceId`, `spanId` (Micrometer Tracing이 MDC에 넣는다. 직접 만들지 않는다) | |

## 10. 식별자 값 형식

| ID | 만드는 곳 | 형식 |
|---|---|---|
| `userId` | traffic-bot | `u_<6자리 숫자>` (`u_000123`). (2026-10-30) 시나리오 실행은 `u_<runKey>_<6자리 숫자>` (`u_3f9a1c2e_000123`). `runKey` = runId 끝 8자, 소문자 16진수 (SIM001 §5.6) |
| `merchantId` | traffic-bot | `m_<4자리 숫자>` |
| `txnId` | fake-pg | `pg_<ULID>` |
| `eventId` | 각 발행자 | UUIDv7 (시간 정렬). 발행 시도마다 새로 만든다. 같은 사실의 재발행도 새 `eventId`이고, 중복 판별은 업무 키(`txnId` 등)로 한다 (SIM001 §8.1). 생성기는 `libs/shared` (`Clock` · `Random` 주입) |
| `alertId` | detection-service | **UUIDv5**(namespace 고정, `"<txnId>:<ruleSetVersion>"`) — 결정적 |
| `caseId` | alert-service | UUIDv7 |
| `runId` | traffic-bot | UUIDv7 |
| `Idempotency-Key` (fake-pg 결제 요청 헤더) | traffic-bot | UUID |

FDS는 외부 식별자(`userId`, `txnId`)를 **불투명 문자열**로 다룬다. 접두어를 파싱해서 의미를 꺼내지 않는다.

## 11. 룰 · 에러코드 · 사유 코드

| 대상 | 규칙 | 예 |
|---|---|---|
| 룰 ID | `R-<카테고리 3자>-<3자리>` | `R-AMT-001` (금액), 이후 `R-VEL-…`(속도), `R-GEO-…`(지역) |
| 에러코드 | `<SUBJECT>_<PROBLEM>` (lab과 동일) | `ALERT_CASE_NOT_FOUND`, `INVALID_LABEL` |
| 판정 SKIPPED 사유 | `SKIPPED_<사유>` | `SKIPPED_UNSUPPORTED_CURRENCY` |
| 시나리오 | `SCREAMING_SNAKE` | `SPIKE_10X`, `DRIFT`, `COLD_LARGE`, `LEGIT_BIG_PURCHASE` |

## 12. 배포

| 대상 | 규칙 | 예 |
|---|---|---|
| compose project | `fds` | |
| 이미지 · 서비스 · 컨테이너 | `fds-<module>` | `fds-detection-service` |
| 네트워크 | `fds-net` (내부) | |
| 포트 | 193xx (ADR-0008 표) | |

## 13. 문서 · 브랜치

| 대상 | 규칙 | 예 |
|---|---|---|
| ADR | `docs/adr/<4자리>-<kebab-제목>.md` | `0009-kafka-client.md` |
| 기능 설계 | `docs/design/F<3자리>-<kebab-제목>.md` | `F001-amount-anomaly-detection.md` |
| 시뮬레이션 설계 | `docs/design/SIM<3자리>-<kebab-제목>.md` (FDS 바깥 시스템) | `SIM001-traffic-simulation.md` |
| 마일스톤 | `docs/plan/M<n>-<kebab>.md` (목표 · DoD · 단계 순서) | `M0-bootstrap.md` |
| 단계 파일 | `docs/plan/M<n>/<NN>-<kebab>.md` (step by step 체크박스) | `M0/01-fake-pg-approval.md` |
| 브랜치 (PR을 쓸 때) | `<type>/<scope>-<kebab-요약>` | `feat/detection-service-amount-rule` |
| 커밋 | `<type>[<scope>] : <한국어 요약>` (`/commit`) | |
