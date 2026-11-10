# M0. 저장소 골격 · 플랫폼 기동 · 기술 리스크 제거

> 상태: Ready · 작성: 2026-10-16 · 관련: [overview §9](../architecture/overview.md#9-로드맵), ADR 0001 · 0003 · 0006 · 0007 · 0008 · 0009 · 0014

## 목표

**M0이 끝나면 "도메인 코드만 쓰면 되는 상태"여야 한다.** M1부터는 빌드, 설정, 인프라, 라이브러리 호환 문제로 멈추지 않는 것이 목표다.
그래서 M0의 절반은 골격 작성이고, 나머지 절반은 **스파이크(§6)로 ADR의 "M0에서 확인" 항목을 모두 닫는 일**이다.

## 완료 기준 (DoD)

- [ ] `./gradlew build`가 전체 모듈에서 통과한다 (빈 모듈 포함, Konsist 테스트 포함).
- [ ] 홈서버에서 `api-gateway`, `hello-service`(스파이크용)가 떠 있고, gateway가 고정 URL(`fds.services.<svc>.url`)로 hello-service에 라우팅한다. (2026-10-29) Eureka는 ADR-0014로, (2026-11-02) Config Server는 ADR-0017로 없앴다.
- [ ] Grafana(Tempo)에서 HTTP trace(`traffic-bot → fake-pg`, gateway가 생기면 `gateway → hello-service`)와 `producer → consumer` Kafka trace가 보이고, Loki에서 같은 `traceId`로 로그가 묶인다. (2026-11-07) Pinpoint는 ADR-0018로 없앴다. Tempo · Alloy OTLP는 lab-server 선행 작업이다
- [ ] §6 스파이크 S1~S7의 결과가 이 문서 §8에 기록되어 있고, 영향받는 ADR이 갱신되어 있다.
- [x] 스파이크용 코드(`hello-service` 등)는 삭제했거나 `spike/`로 격리해서 M1 코드와 섞이지 않는다. (2026-10-27) S3 스파이크 모듈 `spike/kafka-listener`를 지웠다. 결과는 §8과 ADR-0009에 남아 있고 코드는 git 히스토리에 있다
- [x] **fake-pg (§10)**: curl 결제 요청 → `payment.transaction.authorized.v1`에 이벤트가 쌓이고, 같은 `Idempotency-Key`로 다시 보내면 같은 `txnId`가 돌아온다. 이벤트 JSON이 contracts 스냅샷과 같다.

## 진행 순서

```mermaid
flowchart LR
  A["0 인프라 확인 ✅<br/>DB·롤 생성 ✅"] --> B["1 버전 확정"]
  B --> C1["2a 최소 플러그인<br/>kotlin · ktor-app · testing"]
  C1 --> E["4 contracts 최소분<br/>+ ContractJson"]
  C1 --> G1["7a 토픽 스크립트 · 로컬 compose<br/>fake-pg 마이그레이션"]
  E --> P["10 fake-pg"]
  G1 --> P
  P --> C2["2b spring-service · domain<br/>+ Konsist"]
  C2 --> D["3 libs/shared"]
  C2 --> F["5 platform"]
  D --> S2["S2 Exposed"]
  D --> S3["S3 spring-kafka"]
  D --> S7["S7 Redisson"]
  F --> S1["S1 Tracing(OTel)"]
  S1 --> S5["S5 Kafka trace"]
  S3 --> S5
  F --> G2["7b 배포 (Dockerfile · deploy)"]
  G2 --> S6["S6 메모리 실측"]
```

**fake-pg를 M1에서 앞당겼다 (2026-10-18).** 모든 흐름의 출발점이라, 먼저 있으면 S3·S5 같은 스파이크를 실제 이벤트로 돌릴 수 있다. fake-pg는 Ktor 앱이라 Spring 쪽 스파이크(S2·S3·S7)의 결과와 무관하다. S1이 실패해도 toolchain 값만 바뀐다.
3(shared)과 5(platform)는 서로 독립이라 병렬로 진행할 수 있다. 스파이크는 각각의 선행 작업이 끝나는 대로 바로 돌리고, 우선순위는 S3 → S7 → S2 → S1·S5 → S6이다.

---

## 0. 인프라 사전 확인 (코드 작성 전)

| # | 확인 항목 | 방법 | 기록할 것 |
|---|---|---|---|
| 0-1 | Pinpoint **버전**, collector 주소/포트, **지원 JDK** | 홈서버 Pinpoint 컨테이너 이미지 태그 확인, 릴리스 노트 대조 | 버전, collector host:port, JDK 25 지원 여부 |
| 0-2 | Kafka 브로커 수, `auto.create.topics.enable`, 기본 retention | `kafka-configs --describe --entity-type brokers` | RF 상한, 자동 생성 여부 |
| 0-3 | Postgres에 `CREATEDB` 권한이 있는 계정 | lab의 `init-databases` 방식 그대로 | 사용할 계정 |
| 0-4 | Redis `requirepass`, 다른 프로젝트의 key prefix와 겹치지 않는지 | `redis-cli --scan --pattern 'fds:*'`가 비어 있는지 | - |
| 0-5 | N100 여유 메모리 | `free -m`, `docker stats --no-stream` | 현재 사용량, FDS에 쓸 수 있는 예산 |
| 0-6 | 포트 193xx 대역이 비어 있는지 | `ss -tlnp \| grep ':193'` | - |

> 0-1에서 JDK 25를 지원하지 않는 것이 확인되면, **골격을 만들기 전에** ADR-0001(JDK 21 vs Pinpoint 포기)부터 정한다. toolchain을 나중에 바꾸면 비용이 커진다.

### §0 결과 (2026-10-16, 읽기 전용 점검) — 상세는 ADR-0008 "실측 환경"

| # | 결과 | 후속 |
|---|---|---|
| 0-1 | Pinpoint 3.1.1. JDK 25 컨테이너에 agent를 붙였을 때 기동과 AgentInfo 전송 시도까지 정상 | ✅ JDK 25 유지 (ADR-0001), 실제 계측은 S1에서 확정 |
| 0-2 | 브로커 1대(RF 1), **자동 토픽 생성 켜짐 + 기본 파티션 1** | ⚠ 토픽 생성 스크립트를 앱보다 먼저 실행하고, 앱 기동 시 파티션 수 검증 (§3, §7) |
| 0-3 | `postgres` 롤 없음, superuser는 1개(`DB_ADMIN_USER`). **`fds_transaction`, `fds_alert`가 이미 있음** (이전 프로젝트, 0건) | ❓ 결정 필요: 삭제 후 재생성(권장) |
| 0-4 | `fds:*` 충돌 없음. Pinpoint 전용 Redis(6381)는 사용 금지 | ✅ |
| 0-5 | 가용 약 17GB, FDS 예산 최대 약 8GB | ✅ `mem_limit` 초안 합계 약 4.3GB (ADR-0008) |
| 0-6 | 193xx 전부 비어 있음 | ✅ |

후속 결정 (확정): ① 기존 `fds_transaction`·`fds_alert` 삭제 후 새로 생성 ② Pinpoint는 Docker 네트워크로 `pinpoint-collector`에 연결 (2026-11-07 ADR-0018로 대체) ③ 앱 전용 롤 `fds_app` 신규 생성. ADR-0008 "Phase 0 후속 결정" 참고.

## 1. 버전 확정 → `gradle/libs.versions.toml`

lab-server 값을 출발점으로 쓰고, **최신 patch를 확인해서 고정한다.** 확정 값은 이 표에 적는다.

| 항목 | lab-server | FDS 목표 | 확정 | 메모 |
|---|---|---|---|---|
| Spring Boot | 4.0.0 | 4.1.x (최소 4.1.1) | **4.1.1** | 4.1 라인 최신. 4.2 GA(2026-11) 후 업그레이드 PR을 따로 |
| Spring Cloud | 2025.1.0 | 2025.1.x 중 Boot 4.1 호환 라인 | **2025.1.3** | start.spring.io 호환표: Boot `[4.0.0, 4.2.0-M1)` |
| Kotlin | 2.3.0 | 2.3.x | **2.3.21** | Boot 4.1.1 BOM 관리값과 같다. 2.4.21이 나와 있지만 ADR-0001대로 2.3 라인 유지. Ktor 3.6.0이 stdlib 2.3.21을 요구한다 |
| JDK toolchain | 25 | 25 (0-1 결과에 따라) | **25** | `gradle-daemon-jvm.properties`도 같이. S1에서 최종 확인 |
| Gradle | 9.1 | JDK 25를 지원하는 9.x | **9.3.1** | KGP 2.3.20~2.3.21의 공식 지원 범위가 Gradle 7.6.3~**9.3.0**이다. 최신 9.8.1은 범위 밖이라 쓰지 않는다 (9.3.1은 같은 라인의 patch) |
| Exposed | 1.5.1 | 1.5.x | **1.5.1** | core / r2dbc / json / java-time. 1.5 라인 최신 patch. 1.6.0이 나와 있지만 ADR-0006이 1.5.x라 올리려면 ADR부터 고친다 |
| kotlinx-coroutines | 1.11.0 (BOM override) | Exposed 요구 버전 | **1.11.0** | Boot 4.1.1 BOM은 1.10.2. 루트에서 `kotlin-coroutines.version`을 1.11.0으로 override (Exposed가 1.11.0을 요구) |
| spring-kafka | Boot BOM | Boot BOM | 4.1.1 (BOM) | 버전을 직접 지정하지 않는다 |
| kafka-clients (시뮬레이션 앱) | - | Boot BOM과 같게 | **4.2.1** | fake-pg·traffic-bot은 Spring이 아니라 직접 지정. FDS 서비스가 BOM으로 받는 값과 맞춘다. 브로커 4.0.2와 호환. (2026-11-03) 두 앱도 spring-kafka를 쓰므로(ADR-0013) 이 줄은 Ktor 시절 기록이다. 버전은 spring-kafka 줄을 따른다 |
| Jackson 3 (contracts · 시뮬레이션 앱) | Boot BOM | Boot BOM과 같게 | **3.1.5** | `ContractJson`이 쓰는 버전. Spring이 아닌 모듈도 Boot BOM 값과 맞춘다 (최신 3.2.3은 쓰지 않는다) |
| r2dbc-postgresql (fake-pg) | Boot BOM | Boot BOM과 같게 | **1.1.2.RELEASE** | 서비스는 BOM, fake-pg는 직접 지정 |
| Ktor | - | 3.x 최신 | **3.6.0** | server + client |
| embedded-postgres | 2.2.2 | 동일 이상 | **2.2.2** | 최신 |
| Redisson | 4.6.1 (`-data-40` 교체) | 4.x 최신 (`-data-41` 기본값) | **4.8.0** | starter 4.8.0의 기본 의존이 `redisson-spring-data-41`임을 확인. 교체 불필요 (ADR-0010) |
| Caffeine | - | Boot BOM | 3.2.4 (BOM) | 로컬 캐시 전용 |
| Kotest | - | 최신 | **6.2.6** | runner · property · `kotest-extensions-spring` 모두 같은 버전 (6.x부터 `io.kotest` 그룹에 합쳐짐) |
| MockK | - | 최신 | **1.14.11** | |
| Konsist | - | 최신 | **0.18.1** | |
| Testcontainers | - | Boot BOM | 2.0.5 (BOM) | Redis/Kafka 어댑터 테스트용 |
| Spotless (Gradle plugin) | - | 최신 | **8.10.4** | |
| ktlint | - | 최신 | **1.8.0** | Spotless에서 지정 |
| kotlin-logging | - | 최신 | **8.0.4** | `io.github.oshai:kotlin-logging-jvm` |
| ~~Pinpoint agent~~ | - | - | ~~3.1.1~~ | (2026-11-07) 쓰지 않는다 (ADR-0018). tracing 의존성은 Boot 4.1 BOM에서 고른다 |
| JDA (traffic-bot) | - | 최신 | **6.7.0** | (2026-10-27) Discord 제어 클라이언트 (SIM001 §5.5). 2026-09-20 릴리스. 음성 미사용이라 `club.minnced:opus-java`를 제외한다 |

> 조사일 2026-10-18. 출처: Maven Central 메타데이터, `spring-boot-dependencies:4.1.1` BOM, start.spring.io 호환표, Kotlin 공식 KGP–Gradle 호환표.
> Kotlin 호환 확인: Ktor 3.6.0(stdlib 2.3.21 요구), Kotest 6.2.6·MockK 1.14.11(2.2.21 이상), Exposed 1.5.x(2.3 라인)이 모두 Kotlin 2.3.21과 맞는다.

## 2. Gradle 골격

> 2a·2b를 한 번에 만들었다 (2026-10-18, Claude 작성). 전체 `./gradlew build` 통과, 경고 없음. 남은 것은 Konsist 규칙뿐이다.
> 로컬 실행: `JAVA_HOME`을 JDK 25로 두고 `./gradlew build` (데몬은 `gradle-daemon-jvm.properties`가 25로 고정).

- [x] 루트 `settings.gradle.kts`: 모듈 include, `includeBuild("build-logic")`. Gradle wrapper 9.3.1
- [x] `gradle/gradle-daemon-jvm.properties`: `toolchainVersion=25`
- [x] `gradle.properties`: configuration cache, parallel, build cache
- [x] `build-logic/` convention plugins (version catalog는 `FdsCatalog.kt`로 이름 조회)
  - [x] `fds.kotlin`: toolchain 25, `-Xjsr305=strict`, JUnit Platform, **Spotless + ktlint(`ktlint_official`)**, `check` → `spotlessCheck`. group을 경로에서 계산 (naming §3)
  - [x] `fds.spring-service`: Boot + dependency-management + Spring Cloud BOM + coroutines override + actuator · kotlin-logging. bootJar 이름 = 모듈 이름
    - **웹 스택은 모듈 build에서 고른다.** (2026-10-29) Eureka client는 ADR-0014로, (2026-11-02) Config client와 Bus는 ADR-0017로 모든 모듈에서 뺐다
  - [x] `fds.domain`: 순수 Kotlin. Spring·Exposed·Kafka·Jackson이 **컴파일 클래스패스**에 들어오면 빌드 실패 (실제로 넣어 보고 실패하는 것을 확인)
  - [x] `fds.ktor-app`: Ktor server(Netty) + `ktor-serialization-jackson3` + logback, application plugin. client는 traffic-bot build에서 추가
  - [x] `fds.testing`: Kotest(+ kotest-property), MockK, Konsist. `kotest-extensions-spring`은 `fds.spring-service`에서 추가
- [x] 루트 `.editorconfig` (내용은 `docs/conventions/code-convention.md` §1)
- [x] 빈 모듈 생성: `build.gradle.kts` + 진입점(`@SpringBootApplication` / Ktor `main`) + 헥사고날 패키지 디렉터리(`.gitkeep`). `simulation/quality-report`는 M4에서 추가
  ```
  platform/api-gateway        (discovery-server는 2026-10-29, config-server는 2026-11-02 삭제, ADR-0014 · ADR-0017)
  services/{detection-service, alert-service}/{domain, app}
  simulation/{fake-pg, traffic-bot}
  libs/{kernel, shared, contracts}
  ```
- [ ] Konsist 규칙 (`libs/shared` testFixtures 또는 루트 테스트 모듈)
  - `..domain..`은 `org.springframework`, `org.jetbrains.exposed`, `org.apache.kafka`를 import하지 않는다
  - `..application..`은 `..infrastructure..`를 import하지 않는다
  - `@KafkaListener`는 `..adapter.inbound.message..`에만, `KafkaTemplate`은 `..adapter.outbound.message..`에만 쓴다
  - `@Transactional` 사용 금지 (ADR-0006)
  - `..application..`에서 허용하는 Spring 어노테이션은 핸들러의 `@Service`뿐이다
  - `@Value` 금지, `!!` 금지, `GlobalScope` 금지 (컨벤션 §4·§5·§8)

## 3. `libs/shared` (기술 공통, 도메인 지식 금지)

lab-server의 같은 이름 클래스를 **참고만 하고 복사하지 않는다.** 하나씩 이해하면서 다시 쓴다.

> 2026-10-18 Claude 작성 (사용자 요청). 테스트 9개 통과(embedded-postgres). Spring 쪽은 **자동 설정**(`META-INF/spring/...AutoConfiguration.imports`)으로 서비스에 붙는다 — 서비스의 컴포넌트 스캔(`com.gijun.fds.<svc>`) 밖이라서다.
> 자동 설정이 실제 Spring 컨텍스트에서 동작하는 것은 S3 스파이크 앱에서 확인했다 (MANUAL 강제, 토픽 검증). 그때 `before = KafkaAutoConfiguration` 순서 때문에 `@ConditionalOnBean` 빈이 등록되지 않던 버그를 찾아 `after`로 고쳤다.

- [x] `TransactionPort` (`write { }` / `read { }`, 중첩되면 바깥 트랜잭션에 합류) — `shared.application.port.outbound`. 중첩 합류·롤백 테스트 통과
- [x] `ExposedDatabases.connect()`: 기동 시 메타데이터 warm-up, **재시도 1회 고정** — 블록 예외 시 1회만 실행되는 것 확인 (S2 통과 기준 ③)
- [x] Exposed 헬퍼: `instant` 컬럼(TIMESTAMPTZ↔Instant, 마이크로초 왕복 확인), `jsonbOf`(서비스의 Jackson 매퍼를 받는다)
- [x] `ConstraintViolations.nameOf(e)`: 제약 이름으로 판별 — 진짜 UNIQUE 위반으로 확인
- [x] `DomainException` sealed + 카테고리(400/401/403/404/409/423/503) + `ErrorCode` 인터페이스 — **`libs/kernel`로 분리** (domain 모듈이 shared 없이 상속하도록, 2026-10-18 결정). `GlobalExceptionHandler`는 shared(+ `ApiResponse` 봉투). 리액티브 웹 앱에만 자동 등록
- [x] `PersistenceConfig` → `FdsPersistenceAutoConfiguration`: `fds.db.url`이 있을 때만 풀·`R2dbcDatabase`·`TransactionPort` 빈. `FdsDbProperties`는 `r2dbc:postgresql://`만 받는다
- [x] testFixtures `TestDatabase.migrated("<service>")`: embedded-postgres에 `infra/db/<service>/` 적용 (+ shared 자체 테스트용 `withSchema(...)`)
- [x] 공통 Kafka 기반 (`FdsKafkaAutoConfiguration`)
  - [x] `AckMode.MANUAL`: 리스너 팩토리를 새로 만들지 않고 Boot 기본 팩토리에 `ContainerCustomizer`로 **코드에서 강제**. concurrency는 `spring.kafka.listener.concurrency` 설정값
  - [x] `DefaultErrorHandler` (지수 백오프 500ms×2, 최대 10s, 5회) + `DeadLetterPublishingRecoverer` → `{topic}.DLT`. Boot 기본 팩토리가 `CommonErrorHandler` 빈을 자동으로 쓴다
  - [x] "재시도 대상이 아닌 예외" 분류: `NonRetryableRecordException`(+ `ContractViolationException`) → 바로 DLT. `InfrastructureUnavailableException` → DLT 없이 5초 간격 무한 재시도(그 파티션은 멈춘다, 불변식 5)
  - [ ] consumer `allow.auto.create.topics=false` — `libs/shared`의 `fds-common.yml`에 둔다 (§5)
  - [x] **기동 시 토픽 검증**: `KafkaTopicVerifier`. 서비스가 `RequiredTopics` 빈(`FdsTopics.PARTITIONS`에서 고름)을 정의하면 `KafkaAdmin`으로 존재·파티션 수를 확인하고 다르면 부팅 실패. shared 는 토픽 이름을 모른다
  - [ ] 소비자 멱등 처리 기반 자리 (processed_event 테이블 또는 Redis, 서비스가 선택). 이름에 `Processor` 접미사는 쓰지 않는다 (naming §2.2) — 서비스 구현(M2·M3) 때

## 4. `libs/contracts` (서비스 간 약속만)

- [x] `FdsTopics`: `payment.transaction.authorized.v1`, `fds.alert.raised.v1`, `fds.alert-case.labeled.v1`, `sim.ground-truth.recorded.v1`, `sim.run.started.v1`, DLT 접미사 규칙
- [x] `EventEnvelope<T>`: `eventId`, `eventType`, `schemaVersion`, `occurredAt`, `producer`, `payload`
- [x] value class: `UserId`, `TxnId`(JSON은 문자열 그대로), `Money(amount: Long, currency)` (음수 금지·통화 코드는 생성 시 검증). 파티션 수 `FdsTopics.PARTITIONS`도 contracts에 둔다 (기동 시 토픽 검증과 `create-topics.sh`의 기준)
- [x] `TransactionAuthorizedV1` 페이로드 (F001 §7.1). 나머지 페이로드는 M2/M3에서 추가한다
- [x] JSON 스냅샷 테스트 기반 (`src/test/resources/snapshots/<topic>.json`, F001 §7.1 예시를 손으로 고정): 직렬화 결과를 파일로 고정하고, 필드를 삭제하거나 이름을 바꾸면 실패하게 한다 (ADR-0007)
- [x] **`ContractJson`**: Jackson 3 매퍼 설정 하나 (`Instant`는 ISO-8601 문자열, 모르는 필드 무시, enum은 이름). FDS 서비스와 시뮬레이션 앱이 모두 이것으로 직렬화한다 (ADR-0007). contracts는 Jackson만 의존하고 Spring·Kafka·R2DBC는 의존하지 않는다
- [ ] Spring/Kafka 의존이 없는지 Konsist로 확인

## 5. platform과 공통 설정

> (2026-10-29) `discovery-server`(Eureka)를 지웠다 (ADR-0014). 서비스 주소는 고정 URL이다.

| 앱 | 포트 | 체크 |
|---|---|---|
| `api-gateway` | 19302 | [ ] Spring Cloud Gateway **Server WebFlux** · [ ] 라우트 1개(hello-service), `uri: ${fds.services.<svc>.url}` (`lb://` 미사용) · [ ] 운영자 인증은 M3 이후 (지금은 내부망에서만 노출) |

- [ ] `libs/shared`의 `fds-common.yml` (2026-11-02, ADR-0017): Kafka 직렬화/acks/idempotence, Redis, actuator 노출 범위. 시크릿은 `${ENV_NAME}` 자리표시자로만
- [ ] gateway `application.yml`에 서비스 주소 `fds.services.<svc>.url`(배포값 `http://fds-<module>:<port>`), `application-local.yml`에서 IDE 실행용 `http://localhost:<port>`로 덮는다
- [ ] 서비스별 yml에는 **포트 / DB / group-id만** 둔다

## 6. 스파이크 (기술 리스크 제거)

각 스파이크는 **통과 기준이 명확해야 한다.** 실패해도 괜찮다. 실패하면 대안을 정하고 ADR을 갱신하는 것까지가 M0 범위다.

| # | 검증 | 통과 기준 | 실패 시 |
|---|---|---|---|
| **S1** | (2026-11-07 개정, ADR-0018) Micrometer Tracing(OTel) + WebFlux + coroutine | ① `suspend` 핸들러 → `WebClient` 호출이 한 trace로 이어진다(`/carry`에서 두 앱 traceId가 같다) ② `runBlocking(MDCContext())` 경계 안 로그에 `traceId`가 찍힌다 ③ Discord 입구에서 연 observation이 이어진다 | 끊기는 구간을 기록하고 `txnId` MDC로 잇는다 (overview §7) |
| **S2** | Exposed 1.5 R2DBC + Boot 4.1 + coroutines override | ① 표 왕복 테스트 통과 ② 이벤트 루프에서 첫 쿼리 시 블로킹 경고가 없다 (BlockHound 또는 로그) ③ 트랜잭션 블록 예외 시 1회만 실행된다 | ADR-0006 재검토 |
| **S3** | spring-kafka **`suspend` 리스너** + MANUAL ack | ① 2파티션 × 키 100개 × 각 50건 → **키별 순서 100% 유지** ② 처리 중 프로세스를 kill하면 미ack 레코드만 재수신 ③ `asyncAcks` 동작 확인 | 리스너 안 `runBlocking` 경계 방식으로 전환 (ADR-0009에 기록) |
| ~~S4~~ | 2026-11-02 삭제 (ADR-0017) | - | - |
| **S5** | Kafka trace 전파 | producer와 consumer가 Tempo에서 한 trace로 이어진다 (spring-kafka observation, `traceparent` 레코드 헤더) | `txnId` MDC 상관관계 로그만으로 운영 (overview §7) |
| **S6** | N100 메모리 실측 | gateway + hello-service 기동 후 RSS 측정, `mem_limit` 초안 확정 | ADR-0008 리스크 대응 (Gateway를 M3로 미루는 등) |
| **S7** | Redisson + Boot 4.1 + 코루틴 | ① `RBatch(IN_MEMORY_ATOMIC)`: EXEC 전 연결이 끊기면 아무것도 반영되지 않는다 / 명령 하나가 오류를 내면 나머지가 어떻게 되는지 기록 / 같은 배치를 두 번 보내도 결과가 같다 / `removeRangeByRank(0, -501)`이 500개 이하에서 아무것도 지우지 않는다 (ADR-0011) ② async API를 `await()`로 써도 이벤트 루프 블로킹 경고가 없다 ③ 사용자 1만 명 프로필 갱신 p99 측정 | ADR-0010 재검토 (예: 키 하나에 직렬화한 프로필을 `RBucket`으로 통째로 저장) |

> S3은 F001의 정합성(ADR-0005: userId 직렬 처리, F001 §8: 처리 후 ack)이 그대로 기대는 부분이다. **가장 꼼꼼하게** 본다.

## 7. infra / deploy

- [x] (선행) 기존 `fds_transaction`, `fds_alert` 삭제 → `fds_app` 롤 생성 (ADR-0008) — 2026-10-18 완료. 삭제 전 확인: 거래 0건, 탐지 결과 0건, 접속 0
- [x] `infra/init-databases.sql`: `fds_detection`, `fds_alert`, `fds_fakepg` (이미 있으면 건너뛰기). 실행 계정은 `-U $DB_ADMIN_USER` (`postgres` 롤 없음). owner는 `fds_app`, `PUBLIC` 접속 권한 회수 — 2026-10-18 홈서버 적용 완료, 접속 정보는 `.env`
- [ ] `infra/db/README.md`: 적용 순서와 방법 (사람이 직접 적용)
- [ ] `infra/db/<service>/V1__init.sql`: `processed_event` 베이스라인만 (도메인 표는 M1~M3)
- [x] **(7a)** `infra/db/fake-pg/V1__payment_ledger.sql`: `payment_ledger` 원장 (SIM001 §6.1, 2026-10-19 `payment` 표에서 교체). fake-pg보다 먼저 홈서버와 로컬에 적용한다
- [x] `infra/kafka/create-topics.sh`: 토픽을 **명시적으로 생성** (자동 생성에 기대지 않는다). 2026-10-18 작성, **2026-10-22 홈서버 실행 완료** (FDS 토픽이 없는 상태에서 생성, 9개 파티션 수 검증 통과. 원격에서 `KAFKA_TOPICS_CMD`=Kafka 4.0.2 CLI, `BOOTSTRAP`=호스트 `:9094`로 실행)
  - DLT는 FDS 서비스가 구독하는 토픽(authorized, alert.raised, labeled)에만 만든다. `sim.*`은 quality-report가 읽기만 해서 DLT가 없다
  - `payment.transaction.authorized.v1` 파티션 12, `fds.alert.raised.v1` 6, `fds.alert-case.labeled.v1` 3, `sim.ground-truth.recorded.v1` 6, `sim.run.started.v1` 1, 각 `.DLT`
  - **`.DLT`는 원본과 같은 파티션 수로 만든다.** `DeadLetterPublishingRecoverer`는 기본적으로 원본과 같은 파티션 번호로 보내므로, DLT 파티션이 더 적으면 발행이 실패한다
  - RF = 1 (브로커 1대), retention 7d
  - **어떤 앱보다 먼저 실행한다.** 자동 생성으로 파티션 1개짜리가 이미 생겼다면 지우고 다시 만든다 (파티션 수를 나중에 늘리면 키 순서가 깨진다)
  - 스크립트는 멱등으로 만든다 (`--if-not-exists`) + 마지막에 `--describe`로 파티션 수를 출력한다
- [x] `infra/compose.yaml`: 로컬 개발 + **품질 실행 환경** (Postgres/Redis/Kafka). 운영 인프라를 띄우는 용도가 아니다
  - 기동 시 자동 초기화: `init-databases.sql` → `infra/db/<svc>/V*.sql` → `create-topics.sh`. `docker compose down -v` 후 다시 띄우면 깨끗한 상태가 된다 (SIM001 §7.5)
  - 2026-10-18 실제 기동 검증 완료: Postgres 초기화(롤·DB 3개·`V1__payment.sql` 자동 적용), 토픽 9개 생성·파티션 수 검증, 스크립트 재실행해도 성공(멱등). 값은 `infra/.env`(`infra/.env.example` 참고). 로컬 Kafka는 자동 토픽 생성을 끈다
- [ ] 공용 `Dockerfile`: multi-stage, `ARG MODULE`, BuildKit Gradle 캐시. (2026-11-07) Pinpoint agent는 넣지 않는다 (ADR-0018)
  - (2026-11-03) 루트 `Dockerfile` 작성: `ARG MODULE`(Gradle 경로) + `ARG APP`(bootJar 이름), 비루트(65534) 실행. **Pinpoint agent는 아직 넣지 않았다**
  - (2026-11-03) **BuildKit Gradle 캐시는 뺐다.** 홈서버 `ci-jenkins`의 Docker CLI에 buildx가 없어 classic builder로 빌드되고, `RUN --mount`에서 실패했다 (Jenkins 빌드 #4). 캐시를 쓰려면 Jenkins 이미지에 buildx를 넣어야 한다
- [ ] `deploy/docker-compose.yml`: `fds-net` + `infra-net`(external) + `lab-otlp`(external, trace를 보내는 서비스만, ADR-0018), 서비스별 `mem_limit`(ADR-0008 표), 호스트 노출은 gateway만
  - (2026-11-03) traffic-bot만 등록했다 (`fds-net`, 512m, 포트 미노출). `infra-net`은 Kafka를 쓰는 서비스를 넣을 때 붙인다 → (2026-11-09) fake-pg에 붙였다(`bd5124c`). (2026-11-07) Pinpoint 네트워크는 없앴다. lab-server 중계(`TRAFFIC_BOT_URL`)가 봇에 닿을 네트워크는 아직 정하지 않았다 (SIM001 §5.2)
- [ ] `.env.example`, `deploy/.env.example`: 자격증명 키만 적는다. fallback 기본값을 두지 않는다 (로컬 compose용 `infra/.env.example`은 작성함)
  - (2026-11-03) `deploy/.env.example`에 traffic-bot 키(`DISCORD_BOT_TOKEN`, `DISCORD_GUILD_ID`)를 적었다

## 8. 스파이크 결과 기록

| # | 결과 | 날짜 | 반영한 ADR |
|---|---|---|---|
| S1 | | | |
| S2 | | | |
| S3 | **suspend 리스너 실패 → runBlocking 경계로 확정.** suspend: 키 순서 위반 2122/5000(같은 파티션 동시 처리). runBlocking: 위반 0. 크래시 후 유실 0, MANUAL 중복 961(poll 묶음 커밋) · MANUAL_IMMEDIATE 중복 0이지만 처리량 1/2.7 → MANUAL 유지. asyncAcks=false. shared 자동 설정 순서 버그 발견·수정 | 2026-10-18 | ADR-0009, CLAUDE.md, code-convention §3.3·§5 |
| S5 | | | |
| S6 | | | |
| S7 | | | |

## 9. 문서·규칙 (Claude 담당)

- [x] 프로젝트 `CLAUDE.md` 초안 작성 (2026-10-16): 코드 규칙(헥사고날 패키지, 네이밍, `TransactionPort`, Kafka 규칙, F001 불변식, 리뷰 체크리스트)
- [ ] 골격 PR이 머지된 뒤 `CLAUDE.md`를 실제 경로·클래스명에 맞춰 개정 (S3 결과 반영은 완료: 리스너 suspend 금지)
- [ ] §8 결과를 받아 ADR 0001/0006/0008/0009 개정
- [ ] 골격 PR 리뷰: Konsist 규칙, convention plugin 중복, 시크릿 누출 확인

## M0에서 하지 않는 것

- 도메인 모델, 룰, 테이블 (M1~M2)
- traffic-bot의 실제 기능 (M1). fake-pg의 결제 승인·이벤트 발행은 §10에서 M0으로 앞당겼다
- 운영자 인증, 알림 adapter

## 10. fake-pg (M1에서 앞당김)

설계 정본은 [SIM001 §2.4 · §6](../design/SIM001-traffic-simulation.md). 바깥 시스템이다. (2026-11-03) 두 앱 모두 `libs/shared`를 쓰고 `fds-common.yml`은 import하지 않는다 (ADR-0013 "구현 스택"). 이전 문구 "`libs/contracts`에만 의존하고 `libs/shared`는 쓰지 않는다"(ADR-0002)는 더 이상 유효하지 않다.

> 2026-10-19: 결제 기록을 상태 UPDATE(`payment`)에서 **원장(append-only, `payment_ledger`)** 으로 바꾸고 fake-pg를 처음부터 다시 만든다 (SIM001 §6.1). 이전 구현(9d12baa)에서 확인한 사실(Spring 없는 Exposed R2DBC 동작, `javaUUID()`)은 유효하다.
>
> 2026-10-20: 두 번째 구현(306b2b0 fake-pg · 087dee8 traffic-bot)을 로컬에서 종단 검증한 뒤, 사용자가 처음부터 직접 다시 만들기로 하고 **fake-pg·traffic-bot 구현을 다시 걷어냈다.** 모듈 뼈대(빌드 파일 · 진입점 · 설정)와 `V1__payment_ledger.sql`, contracts(`GroundTruthRecordedV1` · `RunStartedV1` · `Scenario`)는 남겼다. 검증 결과는 아래 "재작성 때 참고"에 둔다.
>
> **2026-10-27: Spring Boot + 헥사고날로 전환했다 (ADR-0013).** fake-pg · traffic-bot의 Ktor 구현을 지우고 `simulation/<app>/{domain,app}` 골격(진입점 · `application.yml` 포트 · 헥사고날 패키지 `.gitkeep`)만 남겼다. 아래 `[x]` 항목은 Ktor 구현의 기록이며 지금 코드는 없다(git 히스토리 `c3cd0cd` 이전). `V1__payment_ledger.sql`과 contracts는 그대로다.
>
> 2026-11-01: fake-pg · traffic-bot을 둘 다 Rust로 만들기로 했다 (ADR-0015).
>
> **2026-11-02: Rust를 버리고 Kotlin + Spring Boot로 돌아왔다 (ADR-0016, 사용자 결정).** SIM001 §2~§7 동작 설계는 유효하다. Ktor · Rust 구현 기록은 아래에 남긴다.

- [x] (2026-11-02) ADR-0016: Kotlin + Spring Boot로 복귀. `simulation/{fake-pg,traffic-bot}` · JDA · settings를 `26fbf19`로 복원하고 Rust workspace 삭제
- [x] (2026-11-03) ADR-0013 미정 항목 결정 ("구현 스택"): 두 앱 모두 `libs/shared` 사용(`fds-common.yml` 미import), Kafka는 spring-kafka, 봇 → fake-pg는 `@HttpExchange`(`suspend`) + timeout 명시 `WebClient`. CLAUDE.md · SIM001 §8 · ADR-0016에 반영
- [ ] fake-pg 재구현 (Spring Boot + 헥사고날, SIM001 §2.4 · §6 동작 설계는 유효)
  - [x] (2026-11-09) 승인 API 준비: spring-kafka · `r2dbc-postgresql` · shared testFixtures 의존성, `application.yml`에 producer(`acks=all` · idempotence · delivery 10s) · `fds.db.*`, 배포 compose에 DB env · `infra-net` (`aaf8bc3` · `bd5124c`). `EchoWebAdapterTracingTest`는 DB 자동 설정을 빼고 돈다
  - [x] (2026-11-09) 응답 · 오류 · 검증 결정 (SIM001 §6.1): 200 `{"data":{"txnId","approvedAt"}}`(`status` 없음), 400은 `INVALID_PAYMENT_REQUEST` 하나, 422 유지
  - [x] (2026-11-10) `libs/kernel`에 422 카테고리(`UnprocessableException`) 추가 + `GlobalExceptionHandler.statusOf` → `UNPROCESSABLE_CONTENT` (SIM001 §6.1). `GlobalExceptionHandlerTest`에 422 케이스
  - [ ] Jenkins Secret file `fds-service-env`에 `FAKEPG_DB` · `DB_USERNAME` · `DB_PASSWORD` 추가 (없으면 compose 전체가 실패한다)
- [ ] traffic-bot 재구현 (SIM001 §2~§5). domain 모델과 Discord `/echo`까지 있다. `SimulationClock` · `RunRandom` · `IdempotencyKeys`는 `dcadef0`을 참고해 다시 만든다
- [ ] 쓰지 않게 된 `fds.ktor-app` 플러그인 · 버전 카탈로그의 Ktor 항목 정리

**종단 확인 순서 (2026-10-27, 사용자 결정).** 단계마다 앞 단계가 실제로 동작하는 것을 본 뒤 넘어간다. 봇 제어의 첫 클라이언트는 Discord다 (SIM001 §5.5)
- [x] 0. (2026-10-27) Discord 어댑터 위치 · 라이브러리 · 명령 형식 결정: traffic-bot `inbound/discord`, JDA, 슬래시 명령 (ADR-0013, SIM001 §5.5)
- [x] (2026-10-30) 입력 경로(콘솔 · Discord · Slack) · 시나리오 실행(`run` · `status` · `cancel`) · 대기열 · 실행 간 userId 분리(`u_<runKey>_<6자리>`) 결정 (SIM001 §5.5 · §5.6 · §7.5, naming §1 · §10). 남은 결정은 SIM001 §5.6 미결 표
- [x] 1. (2026-11-01) Discord 명령 → traffic-bot이 받아 로그를 찍는다. 연결 확인용 `/echo`로 확인 (SIM001 §5.5).
- [x] 1.5. (2026-11-07) Discord `/carry <message>` → traffic-bot → fake-pg `POST /v1/echo` → `traffic-bot : <시각>` · `fake-pg : <시각>`을 붙여 돌려받는다 (SIM001 §5.5 · §6.3). 봇의 `@HttpExchange` 클라이언트 · `sim.fake-pg.*` 설정과 fake-pg의 첫 web 계층을 여기서 만든다
  - [x] fake-pg: `libs/shared` 의존 추가, `POST /v1/echo` web adapter + handler(`Clock` 주입). (2026-11-07) `EchoWebAdapterTracingTest`: `traceparent`로 받은 traceId가 응답에 그대로 실린다
  - [x] traffic-bot: outbound client 포트 · `@HttpExchange` 어댑터 · timeout 명시 `WebClient`(Boot 관리 `WebClient.Builder`라야 `traceparent`가 붙는다), `/carry` Discord 어댑터(observation을 연다), `DiscordConfig`에서 명령 한 번에 등록. (2026-11-07) `CarryDiscordAdapterTracingTest`: 봇이 연 trace의 traceId가 fake-pg로 간 `traceparent`와 같고 fake-pg가 돌려준 값과도 같다. fake-pg 호출이 실패하면 실패 메시지로 답한다
  - [x] 두 앱: Micrometer Tracing(OTel bridge) 의존성, stdout JSON 로그, `OTLP_TRACING_ENDPOINT`. 응답의 두 `traceId`가 같으면 전파 확인 (S1 ①). (2026-11-07) Boot 4.1 `spring-boot-starter-opentelemetry`, 키 `management.opentelemetry.tracing.export.otlp.endpoint`, OTLP 메트릭 내보내기는 끈다. JSON 로그는 배포 env `LOGGING_STRUCTURED_FORMAT_CONSOLE=logstash`(로컬 실행은 일반 로그)
  - [x] 배포: `deploy/docker-compose.yml`에 fake-pg 등록(`fds-net`), 봇 env `FAKEPG_BASE_URL`, 두 앱에 `lab-otlp`(external) · `OTLP_TRACING_ENDPOINT=http://lab-alloy:4318/v1/traces`, `deploy/.env.example` 키 추가. (2026-11-07) Jenkins `fds-service` #7
  - (2026-11-07) 홈서버 종단 확인: Discord `/carry` → 봇과 fake-pg의 traceId가 같다(`1d87b6e5…`). Tempo에 한 trace로 span 3개가 부모–자식으로 이어진다: `sim.discord.command`(traffic-bot) → `http post`(traffic-bot WebClient) → `http post /v1/echo`(fake-pg). **S1 ①·③ 통과.** 로그 JSON에는 아직 `traceId` 필드가 없다(Loki에서는 봇이 메시지에 적은 값으로만 찾힌다) → S1 ② 남음
  - (2026-11-07) S1 ②: HTTP suspend 핸들러는 Spring 7이 MDC를 이어 준다(테스트로 확인). Discord 입구는 `TraceIds.coroutineContextOf`로 잇고, 로그를 그 안에서 찍는다. 테스트: `delay` 뒤 · 다른 dispatcher에서도 MDC `traceId`가 같고 끝나면 비워진다. logstash JSON에 `traceId` · `spanId` 필드가 나온다. fake-pg handler에 `echo 수신` INFO 한 줄을 넣었다(연결 확인용이라 양이 적다)
- [ ] 2. traffic-bot → fake-pg 승인 1건 (`Idempotency-Key`, 발행 ack 후 200, 토픽에 레코드 1건)
- [ ] 3. Discord로 시나리오 실행(`/sim run <시나리오>`) → 봇이 거래열을 fake-pg에 보내고 따라잡기 후 끝난다. 실행 중 두 번째 요청은 대기열에 쌓인다 (SIM001 §5.6)
- [ ] 4. 이상 거래 → detection 평가 → `fds.alert.raised.v1` → alert-service 알림 수신. detection · alert 구현이 먼저 있어야 하고, 알림 adapter(Discord 등)는 F001 미결 #1에서 정한다
- [ ] traffic-bot web 서버(19322): `POST /api/sim/echo` · `GET /api/sim/runs/current` (SIM001 §5.1)
  - (2026-11-03) `POST /api/sim/echo` 완료: `inbound/web/echo/EchoWebAdapter`가 Discord `/echo`와 같은 `EchoMessageUseCase`를 부른다. traffic-bot이 `libs/shared`에 의존하기 시작했다(ADR-0013). `GET /api/sim/runs/current`는 실행 구현과 함께 만든다
- [x] (2026-11-02) `lab-server`에 FDS 탭과 dashboard 중계 추가 (저쪽 커밋 `1a2f76b` · `719b08f` · `e4acf6d`, SIM001 §5.2 · §5.4). 공개 경로로 켤지는 미결정이다
- [ ] 봇 제어 공개 경로 결정: SSH 터널 유지 / 중계 + 관리자 전용 + rate 상한 / 로그인만 (SIM001 §5.2)
- [x] (2026-11-02) 홈서버 토픽 재생성: 2026-11-01 Kafka 업그레이드로 토픽 · 메시지 · 오프셋이 전부 삭제됐다. Jenkins 잡 `fds-service`를 실행하면 `create-topics.sh`의 9개를 만든다
- [x] (2026-11-02) Jenkins 잡 활성화: `Jenkinsfile`을 push하고 Jenkins에서 설정을 다시 읽는다.
- [x] (2026-11-03) Jenkins 잡에 빌드 · 배포 단계 추가: `Deploy` 단계가 Secret file `fds-service-env`를 `--env-file`로 넘겨 `docker compose build` · `up -d`를 한다. 파라미터 `SERVICE`(all · traffic-bot)
- [x] (2026-11-02) Config Server · Bus 제거 (ADR-0017): 모듈 · 의존성 · `create-topics.sh`의 `fds.platform.bus` 삭제
- [ ] 홈서버 브로커의 `fds.platform.bus` 토픽 삭제
- [x] (2026-11-07, lab-server 작업) Tempo 추가 · Grafana 데이터소스(Loki `traceId` → Tempo 링크) · Alloy OTLP 수신 → Tempo, fds 컨테이너가 OTLP에 닿는 네트워크 결정 (ADR-0018 선행 작업)
  - (2026-11-07) lab-server에 작성하고 홈서버 격리 네트워크에서 span 1건 왕복 확인. 네트워크는 `lab-otlp`(external), 주소 `http://lab-alloy:4318/v1/traces`. lab-server `47c4280` · `3b61d67` · `1912b33`(Grafana `trace` 대시보드), Jenkins `lab-server` #43 배포. 배포 후 `lab-otlp`로 span 1건 → Alloy 200 → Tempo 200, Grafana Tempo 데이터소스 health OK, Grafana 경유 trace 조회 200
- [ ] 로컬 `infra/compose.yaml`의 Kafka 이미지 4.0.2를 홈서버 4.4.0과 맞출지 확인
- [ ] FDS 메모리 예산 재계산: 가용 메모리가 17.4GB에서 약 14GB로 줄었다 (ADR-0008)
- [ ] 봇 제어 API 구현과 필드 이름 확정 (SIM001 §5.1 표)
- [ ] 봇 배포: dashboard와 같은 Docker 네트워크에 두고, `lab-server` Secret에 `TRAFFIC_BOT_URL` 설정
- [ ] 5. 봇 제어 화면 종단 확인 (SIM001 §5.4). 이전 계획: `sim-console` (ADR-0002 개정 2026-10-20): React + Vite + TypeScript, 봇 제어 API 클라이언트. **봇 제어 API가 먼저 있어야 한다.** 순서는 fake-pg 마무리 → 봇 제어 API → Discord 제어(SIM001 §5.5) → 콘솔 (2026-10-27). 스캐폴드할 때 `.gitignore`에 `node_modules`·`dist`를 넣는다
- [ ] Slack adapter (`inbound/slack`). 순서 · 연결 방식은 SIM001 §5.6 미결

**구현 기록: Rust 구현 (코드 없음, `a45a07c`).** 할 일 목록이 아니다. 실제 DB · 브로커 확인 결과는 새 구현의 비교 기준으로 쓴다

- [x] (2026-11-01) ADR-0015 구현 결정: `domain` + `app` 크레이트, `simulation/` workspace, `axum` · `tokio` · `sqlx` · `rdkafka` · `serenity`, Rust 컨벤션, `simulation/Dockerfile`. 남은 미정은 Slack · CI
- [x] (2026-11-01) Kotlin 모듈 `simulation/{fake-pg,traffic-bot}` · JDA 버전 항목 · settings 등록 삭제 (ADR-0015). 코드는 git 히스토리 22b8848 이전에 있다
- [x] (2026-11-01) `simulation/` workspace 생성: `contracts` · `fake-pg/{domain,app}` · `traffic-bot/{domain,app}` 빈 크레이트. `cargo check` · `cargo test` 통과
- [x] (2026-11-01) `rdkafka` Windows 빌드 확인 (ADR-0015): `rdkafka` 0.39 + `cmake-build`, CMake 4.4.5, MSVC 14.44로 빌드하고 `acks=all` · idempotence · `murmur2_random` 설정이 통과했다. 홈서버 브로커 메타데이터로 `payment.transaction.authorized.v1` 12 파티션을 읽었다. 레코드 발행 ack는 확인하지 않았다 (아래 fake-pg 확인 항목)
- [x] (2026-11-01) 개발 PC에 CMake 4.4.4 설치 (`rdkafka` `cmake-build`에 필요)
- (미완) `simulation/Dockerfile`에 CMake · C++ 컴파일러를 넣는다
- [x] (2026-11-01) `rustfmt` · `clippy` 컴포넌트 설치
- [x] (2026-11-01) Kotlin으로 진행했던 traffic-bot을 Rust로 이식: `sim-contracts`(envelope · `RunStartedV1` · `Scenario` · `SimulationPhase` · `UserId`, 스냅샷 비교 테스트), domain(`SimulationClock` · `RunRandom` · `IdempotencyKeys` · `Persona` · `PersonaSpecModel` · `RunSpecModel` · `RunStatus` · `EligibilityRule`), app(`application/echo` · `config` · `infrastructure/discord`). 기동 · 명령 등록 · Discord 연결 확인
- [x] (2026-11-01) traffic-bot 테스트 삭제. Rust 테스트 코드는 계약 스냅샷 비교만 남긴다 (ADR-0015)
- [x] (2026-11-02) fake-pg 재구현 (Rust, SIM001 §2.4 · §6). 표는 `infra/db/fake-pg/V1__payment_ledger.sql`을 그대로 쓴다
  - [x] (2026-11-01) 구조 결정: 테스트 코드와 trait 없음, `DECLINED` 미구현 (SIM001 §8.0, ADR-0015). 아래 순서로 만든다
  - [x] (2026-11-02) domain: `LedgerState` · 같은 키 다른 본문 판정 · 미래 시각 판정 · `txnId`(ULID) · 마이크로초 절단 (`TransactionAuthorizedV1` · `TxnId`를 `sim-contracts`에 먼저 둔다, 아래 항목)
  - [x] (2026-11-02) DB: `sqlx` 런타임 쿼리 함수로 `payment_ledger` 조회 · 추가. env `FAKEPG_DB` · `DB_USERNAME` · `DB_PASSWORD`. 테스트용 PostgreSQL은 두지 않는다 (2026-11-01, ADR-0015). 쿼리와 제약은 아래 curl 확인에서 본다
  - [x] (2026-11-02) Kafka: `rdkafka` producer(`acks=all` · idempotence · `murmur2_random`, key = `userId`), 기동 시 토픽 파티션 수 검증, 레코드 timestamp 미지정 (SIM001 §2.5). 같은 키가 Java 클라이언트와 같은 파티션으로 가는지 확인한다. env `KAFKA_BOOTSTRAP_SERVERS`
  - [x] (2026-11-02) handler: §6.1 1~5단계, UNIQUE 위반 재조회 최대 3회
  - [x] (2026-11-02) `POST /v1/payments`: `Idempotency-Key` 필수, 원장 `AUTHORIZED → PUBLISHED`, 발행 ack 후 200, 같은 키 · 다른 본문 422, `approvedAt` 마이크로초 절단, 선택 필드 `simulatedApprovedAt`(미래면 거부) (SIM001 §6.1)
  - [x] (2026-11-02) curl로 확인: 같은 키 재요청이면 같은 `txnId`에 발행 1건, 토픽 레코드 1건, envelope가 contracts 스냅샷과 같다, 브로커를 내리면 503 후 복구하고 재시도하면 같은 `txnId`, 같은 키 병렬 요청에도 발행 판정 1건
    - (2026-11-02) 실제 DB · 브로커로 확인. 사용자 `u_smoke_1793551007_{a,b,c,d}` 기록과 레코드 4건이 남았다. 같은 키 재요청은 같은 `txnId`에 재발행 없음, 다른 금액 422, 미래 시각 400 + 기록 없음, 과거 `simulatedApprovedAt`은 마이크로초로 절단. 잘못된 브로커 주소로 503을 낸 뒤 정상 서버로 재시도하면 같은 `txnId`로 발행. 같은 키 병렬 8건은 전부 같은 `txnId`, 원장 2행, 레코드 1건. envelope 키가 스냅샷과 같고 `occurredAt = approvedAt`, 레코드 timestamp는 발행 시각. 파티션 4건이 Java murmur2를 Python으로 옮겨 계산한 값과 일치 (실제 Java 클라이언트로 재본 것은 아니다). UNIQUE 재조회 분기를 실제로 탔는지와 3회 초과 503은 확인하지 못했다
- (미완) traffic-bot 재구현 (Rust, SIM001 §2~§5). domain 모델과 `/echo`는 이식했다
  - (미완) 봇 HTTP 클라이언트 결정 (ADR-0015에서 구현할 때 정하기로 했다). (2026-11-03) Kotlin 복귀 후 ADR-0013에서 `@HttpExchange`로 정했다
  - (미완) 다음 순서로 만든다: 제어 API(§5.1) → 거래 생성 → 정답 · 실행 명세 발행(§5.3)
- [x] (2026-11-01) `RunStartedV1` · `Scenario`를 Kotlin 스냅샷과 비교하는 테스트 (`simulation/contracts/tests/snapshots.rs`, ADR-0015)
- [x] (2026-11-02) `TransactionAuthorizedV1`을 `sim-contracts`에 정의하고 스냅샷과 비교 (ADR-0015)
- (미완) `GroundTruthRecordedV1`을 `sim-contracts`에 정의하고 스냅샷과 비교 (ADR-0015)

**구현 기록: Ktor 구현 (코드 없음, git 히스토리 `c3cd0cd` 이전).** 할 일 목록이 아니다. 할 일은 위 체크리스트만 본다. 아래는 확인한 사실과 비교 기준으로 남긴다. `(미완)`은 Ktor 구현에서 끝내지 못한 항목이다

- [x] 모듈 `simulation/fake-pg` (`fds.ktor-app`), 패키지 루트 `com.gijun.fds.fakepg`. 빌드 의존성(Exposed R2DBC · kafka-clients · embedded-postgres)만 잡힌 상태
- (미완) **DB**: Exposed R2DBC를 직접 쓴다 (r2dbc-pool, 재시도 1회, 기동 시 메타데이터 warm-up). 트랜잭션 헬퍼는 fake-pg 안에 작게 둔다 (shared의 `TransactionPort`를 쓰지 않는다). 접속 정보는 env `FAKEPG_DB`, `DB_USERNAME`, `DB_PASSWORD`. `java.util.UUID` 컬럼은 Exposed 1.x에서 `javaUUID()`
  - [x] (2026-10-25) `PaymentLedgerRepository`: `findEntries(idempotencyKey)`(추가 순서대로)와 `append(entry)`. 트랜잭션은 열지 않는다. 동시 요청이 겹쳐 UNIQUE 3종에 걸리면 `DuplicateLedgerEntryException(constraintName)`을 던지고, 받은 쪽은 새 트랜잭션에서 다시 읽는다. 제약 판별은 main `infrastructure/persistence/ConstraintViolations`(shared 와 같은 방식)로 옮겼다
- [x] **Kafka**: 순수 `kafka-clients` producer. 설정은 HOCON(`fake-pg.kafka.*`): `acks=all`, `enable.idempotence=true`, `StringSerializer`, key = `userId`. 값은 `ContractJson`으로 직렬화한 envelope. 레코드 timestamp는 지정하지 않는다 (SIM001 §2.5)
  - (2026-10-25) `infrastructure/kafka/`: `FakePgKafka.connect(settings)`가 **producer를 만들기 전에 Admin `describeTopics`로 토픽 존재·파티션 수(12)를 확인**한다 (producer 메타데이터 요청은 브로커 자동 생성으로 1 파티션 토픽을 만들 수 있다). 만든 뒤 `partitionsFor`로 메타데이터를 미리 받는다. `Settings`는 `acks=all`·idempotence·`delivery.timeout.ms ≥ linger + request timeout`을 읽을 때 검증한다. env `KAFKA_BOOTSTRAP_SERVERS`
  - `PaymentEventPublisher` 인터페이스(서비스 테스트에서 발행 실패를 흉내 내려고 뺐다, SIM001 §8.2) + `KafkaPaymentEventPublisher`: 콜백을 코루틴으로 바꿔 ack까지 suspend, `send()`는 `Dispatchers.IO`에서 부른다. `eventId`는 `Uuid.generateV7()`, `occurredAt = approvedAt`
  - 기동 모듈은 `fakePg(connectProducer)`로 나눴다. 테스트는 `MockProducer`를 넘긴다. 발행 JSON은 contracts 스냅샷 파일을 직접 읽어 비교한다 (`fds.contract-snapshots`)
  - [x] (2026-10-25) **홈서버** DB·브로커(`:9094`)로 기동 확인: 토픽 검증(12 파티션) 통과, idempotent producer 등록, `:19320` 응답. 이때 `fake-pg.db.url`이 env(`host:port/db`, naming §8)에 스킴을 붙이지 않아 기동이 실패하던 것을 `"r2dbc:postgresql://"${FAKEPG_DB}`로 고쳤다
- (미완) `POST /v1/payments`: `Idempotency-Key` 필수, 발행 ack 후 200, 원장 `AUTHORIZED → PUBLISHED` 기록 (SIM001 §6.1). 선택 필드 `simulatedApprovedAt` (미래면 거부)
  - [x] (2026-10-20) 뼈대: 요청·응답 DTO를 `web/payment/v1/PaymentDtos.kt`로 두고 `ContentNegotiation` + `ContractJson`으로 주고받는다. 응답은 아직 `status`만
  - [x] (2026-10-20) `Idempotency-Key`가 없거나 정식 36자 UUID가 아니면 400 `INVALID_PAYMENT_REQUEST`. 예외는 `exception/FakePgException.kt`(sealed, 상태·코드를 들고 있다)이고 `StatusPages`가 응답으로 바꾼다
  - [x] (2026-10-20) `CallLogging`으로 `Idempotency-Key`를 MDC `idempotencyKey`에 넣고 logback 패턴 `[%X{idempotencyKey}]`로 모든 로그에 찍는다 (naming §9)
  - [x] 같은 키 → 같은 결과, `txnId` 발급, 원장 기록, 발행 ack 후 200
    - (2026-10-25 결정, SIM001 §6.1 구현 규칙) 단계별 짧은 트랜잭션(발행은 트랜잭션 밖), 중복 재조회 최대 3회, 같은 키·다른 본문 422 `IDEMPOTENCY_KEY_MISMATCH`, 발행 실패도 503 `PG_UNAVAILABLE`, `approvedAt` 마이크로초 절단, ULID 직접 구현
    - (2026-10-25) 구현: `domain/payment`(`PaymentModel` · `PaymentLedgerState.of` · `TxnIdGenerator`) + `service/payment/PaymentService.authorize` + Routes 는 DTO ↔ 모델 변환만(값 객체 검증 실패는 400). 응답 `status` · `txnId` · `approvedAt`. 예외 `IdempotencyKeyMismatchException`(422) · `PaymentDeclinedException`(402) · `PgUnavailableException`(503). 0.1% 서버 장애 판정은 아직 없다 (다음 항목)
  - [x] (2026-10-23) 거절 규칙 없이 항상 승인. 상시 0.1%는 원장 조회 전에 기록 없이 503 `PG_UNAVAILABLE` (`fake-pg.failure-rate`, 난수 주입, SIM001 §6.2). 2026-11-01에 0.1% 장애는 설계에서 지웠고 구현에 넣지 않는다
    - (2026-10-25) `domain/payment/ServerFailurePolicy(rate, random).isFailing()`를 `PaymentService.authorize` 맨 앞(재시도 루프 밖, 원장 조회 전)에서 판정. HOCON `fake-pg.failure-rate = 0.001`, 운영 `Random.Default`. 테스트: 장애면 원장 0행·발행 0건, 장애 뒤 같은 키 재시도는 처음 요청처럼 승인, seed 고정 10만 회 중 50~150회, 라우트 503 `PG_UNAVAILABLE`
- [x] 테스트 (Kotest): 같은 키 재요청이면 같은 `txnId` / 발행 실패 시 503 후 재시도하면 같은 `txnId`로 발행 / 원장에 UPDATE 없이 기록만 쌓임 / 같은 키 동시 요청에서 판정 기록이 하나 / 페이로드 스냅샷. `PaymentLedgerTableTest` 왕복 테스트. DB 테스트는 embedded-postgres를 fake-pg 테스트에서 직접 띄운다 (shared testFixtures를 쓰지 않는다)
  - (2026-10-25) `PaymentServiceTest`(12, 진짜 DB + 발행 대역) · `PaymentRoutesTest`(14) · domain 단위 테스트 · e2e(응답 txnId = 발행 레코드 txnId). 페이로드 스냅샷은 `KafkaPaymentEventPublisherTest`
- (미완) 로컬 compose에서 curl로 확인 + 봇 종단 실행 (로컬 볼륨은 2026-10-20에 `down -v`로 초기화했고 `payment_ledger`가 적용돼 있다)
- [x] 홈서버에서 확인 (DoD): 2026-10-22 `create-topics.sh` 실행 완료, `fds_fakepg`에 `V1__payment_ledger.sql` 적용 완료 (`SET ROLE fds_app`으로 적용해 소유자 `fds_app`)
  - (2026-10-25) 로컬에서 홈서버 DB·브로커에 붙인 fake-pg 로 curl: 첫 요청 200(`pg_<ULID>` 발급), 같은 키 재요청은 같은 `txnId`·`approvedAt`으로 200(재발행 없음), 같은 키·다른 금액 422, 키 없음 400. 토픽에는 key = `userId`, CreateTime(발행 시각) 레코드 **1건**, envelope 필드 구성은 contracts 스냅샷과 같고 `occurredAt = approvedAt`. 원장은 `AUTHORIZED`·`PUBLISHED` 두 줄. 테스트 사용자 `u_smoke_000001`(시뮬레이션 사용자와 겹치지 않는 이름)로 남겼다
- (미완) traffic-bot(SIM001 §2~§5). M1 범위지만 fake-pg와 함께 앞당길 수 있다. (2026-10-23) fake-pg 장애 주입 API는 설계에서 지웠다 (SIM001 §6.2) Pinpoint agent는 M1에서 붙인다 (2026-11-07 ADR-0018로 없앰)
  - traffic-bot은 지금 `main()`에서 `Idempotency-Key`를 붙여 fake-pg에 한 번 요청하고 끝난다 (2026-10-20). 제어 API(SIM001 §5.1)를 만들려면 Ktor 서버로 바꿔야 한다
  - [x] (2026-10-26) 패키지 구조를 SIM001 §8.1에 확정하고, 새 용어 `RunStatus` · `Injection` · `InjectionPlan` · `ApprovalHistory`를 naming §1에 추가했다
  - [x] (2026-10-26) Ktor 서버로 전환: `EngineMain` + `module()` → `trafficBot(fakePgEngine)`, HOCON `application.conf`(포트 19322, `sim.fake-pg.base-url = ${FAKEPG_BASE_URL}`, `request-timeout-ms = 15000` > fake-pg `delivery-timeout-ms`). 1회 호출 스파이크는 지웠다
  - [x] (2026-10-26) `infrastructure/client/fakepg/FakePgClient.authorize(idempotencyKey, request)`: `expectSuccess`(503은 `ServerResponseException`), `HttpTimeout`, `ContractJson`. DTO를 fake-pg 계약에 맞췄다(요청 `simulatedApprovedAt`, 응답 `txnId` · `approvedAt`). 테스트는 `MockEngine`
  - [x] (2026-10-26) SIM001 결정: `REALTIME`은 `tps`가 거래 수를 정하고 사용자는 균등 무작위, 금액은 페르소나 분포(§2.2). `GET /api/sim/runs/current` 추가(§5.1 · §5.4). 503 · timeout은 같은 키로 재시도하고, 재시도를 다 쓰거나 400 · 422면 실행을 `FAILED`로 끝낸다(§5.1)
  - [x] (2026-10-26) domain 모델 · 타입 확정(SIM001 §8.1), 대상 배정 · `LEGIT_BIG_PURCHASE` 금액 · 채널 · 국가 · 카드 결정(§3.1 · §4.1), `RunStartedV1`에 `newUserPercent` · `eligibility` 추가(§5.3, 미발행 v1 직접 수정)
  - (미완) 다음: `domain`(clock · persona · `RunRandom` · `IdempotencyKeys`) → `web/run` 제어 API → `service/traffic`

**재작성 때 참고: 두 번째 구현의 로컬 검증 결과 (2026-10-20)**

- 통과한 것: 같은 키로 재요청하면 같은 `txnId`가 오고 발행은 키당 1건이었다. 봇(seed 42, 사용자 200, 90일 따라잡기)으로 12,067건 승인, 정답과 거래가 1:1, 원장 `AUTHORIZED` 수 = `PUBLISHED` 수, 사용자별 파티션 고정, 사용자별 `approvedAt` 역전 0, `SPIKE_10X`는 직전 90일 최대치의 8.2~12.3배. 새 구현의 비교 기준으로 쓸 수 있다
- 결함: `approvedAt`을 나노초(Windows 시계)로 응답·발행하고 원장에는 마이크로초로 반올림해 저장해서, 재요청 응답과 재발행 이벤트의 값이 첫 발행과 달랐다 → 만들 때 마이크로초로 자른다
- 관찰: 따라잡기 처리량이 약 150 tps였다 (설정 500, Windows 로컬). 사용자 1만 명이면 따라잡기에 1시간이 넘게 걸린다
- 같은 키에 본문(금액 등)이 다른 요청: 이전 구현은 첫 결과를 그대로 돌려줬다. 2026-10-25에 422 `IDEMPOTENCY_KEY_MISMATCH`로 정했다 (SIM001 §6.1)
