# 코드 컨벤션

> 상태: Accepted · 2026-10-16 · 기준: lab-server 실제 코드 + 이 문서의 FDS 고유 규칙

이 문서는 **코드를 어떻게 쓰는가**를 정한다. 무엇을 만드는가(설계)는 `docs/design`, 왜 그렇게 정했는가는 `docs/adr`에 있다.
여기 적힌 규칙은 취향이 아니라 **고정값**이다. 리뷰에서는 이 문서를 근거로 지적한다. 바꾸고 싶으면 먼저 이 문서를 고치는 PR을 연다.

## lab-server와 다른 점 (한눈에)

| 항목 | lab-server | FDS |
|---|---|---|
| 방향 패키지 | `port/in`, `adapter/in` (백틱 필요) | **`port/inbound`, `port/outbound`, `adapter/inbound`, `adapter/outbound`** |
| 포매터 | 없음 | **ktlint (`ktlint_official`) + `.editorconfig`**, 빌드에서 검사 |
| 테스트 | JUnit5 + kotlin-test | **Kotest + MockK** (+ kotest-property) |
| 도메인 모듈 | 서비스 모듈 안 패키지 | **별도 Gradle 모듈** (`services/<svc>/domain`) |
| 그 외 | - | 위에 적지 않은 것은 lab-server와 같다 (`Model` 접미사, 핸들러 `@Service`, `TransactionPort`, 묶음 파일 …) |

---

## 1. 포매팅 · 정적 검사

- **ktlint**를 Spotless로 붙인다. `build-logic`의 `fds.kotlin` convention plugin에서 모든 모듈에 적용한다.
  - `./gradlew spotlessApply`로 자동 수정하고, `check`에 `spotlessCheck`를 건다 (CI·커밋 전에 실패하면 고친다).
- 스타일은 **`ktlint_official`**. 최대 줄 길이 140, 들여쓰기 4칸, 와일드카드 import 금지, **trailing comma 사용**(선언·호출 모두).
- 저장소 루트 `.editorconfig` (M0에서 추가):

```editorconfig
root = true

[*]
charset = utf-8
end_of_line = lf
insert_final_newline = true
trim_trailing_whitespace = true

[*.{kt,kts}]
indent_size = 4
max_line_length = 140
ktlint_code_style = ktlint_official
ij_kotlin_allow_trailing_comma = true
ij_kotlin_allow_trailing_comma_on_call_site = true
ij_kotlin_imports_layout = *
ij_kotlin_name_count_to_use_star_import = 2147483647
ij_kotlin_name_count_to_use_star_import_for_members = 2147483647

[*.{yml,yaml,json,md,sql}]
indent_size = 2

[*.md]
trim_trailing_whitespace = false
```

- IntelliJ는 `.editorconfig`를 따르게 두고, 별도 code style 설정을 커밋하지 않는다 (`.idea/`는 미추적).

## 2. 네이밍

### 2.1 패키지

- 루트 패키지: `com.gijun.fds.<svc>` (`detection`, `alert`, `fakepg`, `trafficbot`), 공유 모듈은 `com.gijun.fds.shared`, `com.gijun.fds.contracts`.
- 패키지 경로는 전부 **소문자 한 단어**이고, 복합어는 붙여 쓴다(`spendingprofile`, `alertcase`). 애그리거트 디렉터리는 **단수**로 쓴다.
- 방향 패키지는 **`inbound` / `outbound`** 다. `in`/`out`은 쓰지 않는다.

### 2.2 클래스 · 파일

| 대상 | 클래스 이름 | 파일 | 위치 |
|---|---|---|---|
| 도메인 모델 | `<Name>Model` (`SpendingProfileModel`, `AlertCaseModel`) | 클래스당 1파일 | `domain/<agg>/model/` |
| 값 객체 | 의미 이름 그대로 (`Amount`, `RuleSetVersion`) | 클래스당 1파일 | `domain/<agg>/vo/` |
| enum | 의미 이름 (`Severity`, `Decision`) | 클래스당 1파일 | `domain/<agg>/enums/` |
| 도메인 서비스 | 동작·개념 이름 (`AmountAnomalyEvaluator`, `BaselineCalculator`) | 클래스당 1파일 | `domain/<agg>/service/` |
| 도메인 예외 | `<What>Exception` | **애그리거트별 묶음** `<Agg>Exceptions.kt` | `domain/<agg>/exception/` |
| 에러코드 | `<Svc>ErrorCode` enum (서비스당 1개) | `<Svc>ErrorCode.kt` | `shared/domain/exception/` |
| 커맨드 / 쿼리 | `<동사><명사>Command` / `…Query` | 묶음 `<Agg>Commands.kt` / `<Agg>Queries.kt` | `application/dto/command`, `…/query` |
| 결과 | `<동사><명사>Result` (**UseCase마다 하나**) | 묶음 `<Agg>Results.kt` | `application/dto/result/` |
| 인바운드 포트 | `<동사><명사>UseCase` | 묶음 `<Agg>CommandUseCases.kt` / `<Agg>QueryUseCases.kt` | `application/port/inbound/` |
| 핸들러 | `<Agg>CommandHandler` / `<Agg>QueryHandler` | 클래스당 1파일 | `application/handler/` |
| 아웃바운드 포트 | `<Agg><Command\|Query><Infra>Port` (`SpendingProfileCommandCachePort`) | 묶음 `<Agg><Infra>Ports.kt` | `application/port/outbound/<infra>/` |
| 포트 구현 | `<Agg><Infra>Adapter` | 묶음 `<Agg><Infra>PortAdapters.kt` | `infrastructure/adapter/outbound/<infra>/…` |
| 표 정의 | `<Agg>Table` (`object`) | 클래스당 1파일 | `…/outbound/persistence/<agg>/` |
| REST 진입점 | `<Name>WebAdapter` (`Controller` 금지) | 클래스당 1파일 | `…/inbound/web/<agg>/` |
| 요청 / 응답 DTO | `<동사><명사>Request` / `<명사>Response` | 묶음 `<Agg>Dtos.kt` | `…/inbound/web/<agg>/dto/` |
| Kafka 리스너 | `<Event>Listener` (`PaymentAuthorizedListener`) | 클래스당 1파일 | `…/inbound/message/` |
| HTTP 조회 클라이언트 | `<Target>HttpClient` (`@HttpExchange` 인터페이스) | 클래스당 1파일 | `…/outbound/client/` |
| 설정 바인딩 | `<Topic>Properties` (`AmountRuleProperties`) | 클래스당 1파일 | `infrastructure/config/` |
| 스프링 설정 | `<Topic>Config` | 클래스당 1파일 | `infrastructure/config/` |
| 계약 페이로드 | `<Event>V<N>` (`PaymentAuthorizedV1`) | 이벤트당 1파일 | `libs/contracts/.../message/` |

- `<Infra>` 접미사는 고정이다: DB `Persistence`, Kafka `Message`, Redis `Cache`, HTTP `Client`.
- 묶음 파일명은 선언 개수와 상관없이 **복수형**이다. 서로 다른 애그리거트를 한 파일에 섞지 않는다.
- 금지 접미사: `Service`(도메인 서비스 클래스 이름으로), `Impl`, `Manager`, `Util`/`Utils`, `Helper`, `Dto`(단일 클래스명으로).

### 2.3 함수 · 변수

- 인바운드 포트는 **1 UseCase = 1 메서드**다. 메서드 이름은 인터페이스 이름에서 `UseCase`를 뗀 camelCase다: `EvaluateTransactionUseCase.evaluateTransaction(command)`.
- 아웃바운드 포트 메서드는 의도를 드러내는 동사로 쓴다: `findSnapshot`, `applyEvaluation`, `appendNotification`. `process`, `handle`, `doXxx`는 쓰지 않는다.
- Boolean은 `is`, `has`, `can`으로 시작한다. 컬렉션은 복수형이다.
- 상수는 `const val`만 `SCREAMING_SNAKE_CASE`다. 나머지 `val`은 camelCase.
- 약어도 단어처럼 쓴다: `TxnId`, `HttpClient`, `userId` (`TXNId`, `HTTPClient` 금지).

## 3. 레이어별 규칙

### 3.1 domain (별도 Gradle 모듈, 순수 Kotlin)

- 의존은 Kotlin 표준 라이브러리와 `libs/contracts`의 값 타입뿐이다. **Spring · Exposed · Kafka · Jackson import 금지**(Konsist로 강제).
- 모델은 **불변 `data class`** 다. 상태 변경은 `copy()`나 의미 있는 메서드(`fun markPending(): EvaluationModel`)로 새 인스턴스를 돌려준다. `var` 금지.
- 저장 전 식별자가 없는 모델은 `id: Long?`(lab 방식)으로 둔다. 자연 키가 있으면(`TxnId`) 그것을 식별자로 쓴다.
- 불변식은 **값 객체의 `init { require(...) }`** 에서 지킨다. 생성 경로가 여러 개면 `companion object { fun of(raw): X }`를 둔다.
- 도메인 서비스는 상태 없는 클래스(또는 `object`)다. **I/O · 시계 · 난수를 직접 부르지 않는다.** 필요하면 인자(`Clock`, `now: Instant`, `Random`)로 받는다.
- 탐지 룰은 순수 함수다: `fun evaluate(txn, snapshot, ruleSet): DecisionModel` (CLAUDE.md 불변식 6).
- 결과가 여러 갈래면 `sealed interface`로 표현하고, `when`은 `else` 없이 전부 나열한다.

### 3.2 application

- 핸들러에만 **`@Service`** 를 붙인다 (lab과 동일). 그 밖의 Spring 어노테이션(`@Transactional`, `@Value`, `@Component` 등)은 application에 두지 않는다.
- 트랜잭션은 핸들러가 **`TransactionPort.write { }` / `read { }`** 로 연다. 어댑터는 열지 않는다.
- 한 핸들러가 command UseCase와 query UseCase를 함께 구현하지 않는다.
- 핸들러가 하는 일은 **순서 조립**이다: 포트로 읽고 → 도메인에 판단을 맡기고 → 포트로 쓴다. 비즈니스 판단(`if amount > …`)은 domain으로 내린다.
- 아웃바운드 포트는 애그리거트마다 **Command / Query로 나눈다** (lab 방식): `SpendingProfileCommandCachePort`, `SpendingProfileQueryCachePort`.
- 포트 시그니처에는 domain 타입과 contracts 값 타입만 쓴다. `ResultRow`, `ConsumerRecord`, `ServerWebExchange`가 보이면 위반이다.
- 결과 DTO는 도메인 모델을 그대로 노출하지 않는다. `companion object { fun from(model): XxxResult }`로 매핑한다.

### 3.3 infrastructure

- **WebAdapter**: HTTP를 벗겨 커맨드/쿼리로 바꾸고, UseCase를 부르고, 결과를 응답 DTO로 감싼다. 그 밖의 판단은 하지 않는다. 주입받는 것은 UseCase 인터페이스뿐이다.
  - 요청 DTO는 `fun toCommand(...)` / `toQuery(...)`, 응답 DTO는 `companion object { fun from(result) }`.
- **Kafka 리스너**: 페이로드를 역직렬화해 커맨드로 바꾸고 UseCase를 부른다. ack 규칙과 순서 규칙은 ADR-0009와 CLAUDE.md "Kafka 규칙"을 따른다.
  - `suspend` 리스너를 쓸 수 없으면(S3 결과) 리스너 메서드 안에서만 `runBlocking(MDCContext()) { … }`를 쓴다. 이 경계를 application으로 내리지 않는다.
- **Table**: `object <Agg>Table : Table("snake_case")`이고, 컬럼은 `infra/db/<svc>/` DDL과 **이름·순서를 그대로** 맞춘다. `toModel(row)`와 `assign(statement, model)`을 같이 둔다. `IdTable`과 DAO는 쓰지 않는다.
- **PortAdapters**: 한 파일에 그 애그리거트·인프라의 Command/Query 어댑터를 함께 둔다. `@Component`.
- **외부 호출**(HTTP, Redis)은 timeout을 명시한다. 인프라 예외는 어댑터에서 분류해 넘긴다 (재시도 가능 여부, §5).

## 4. Kotlin 관용구

- **`!!` 금지.** `requireNotNull(x) { "이유" }`(인자), `checkNotNull(x) { "이유" }`(상태)을 쓴다. 메시지에 "왜 null이면 안 되는지"를 적는다.
- `lateinit` 금지 (테스트 제외). 의존성은 생성자 주입만 쓴다.
- 컬렉션은 읽기 전용 타입(`List`, `Map`)으로 노출한다. `MutableList`를 반환하지 않는다.
- 같은 타입의 인자가 2개 이상이거나 인자가 4개 이상이면 **이름 있는 인자**로 호출한다.
- 식 본문(`= …`)은 한 줄로 끝나는 함수에만 쓴다. 분기가 있으면 블록 본문으로 쓴다.
- scope 함수(`let`, `also`, `apply`, `run`)는 한 단계까지만 중첩한다. `?.let { … } ?: …` 체인이 두 번을 넘으면 `if`/`when`으로 푼다.
- `data class`에 로직을 넣지 않는다 (계산 프로퍼티 정도는 괜찮다). 의미 있는 동작은 도메인 메서드나 서비스로 둔다.
- 확장 함수는 그 타입을 쓰는 파일 안 `private`으로 두는 것이 기본이다. 여러 곳에서 쓰면 `<Type>Extensions.kt`로 뺀다.
- 금액은 `Long`이다. `Double`은 통계 계산 지역 변수에서만 쓴다. `BigDecimal`도 쓰지 않는다 (KRW 원 단위, 소수점 없음).

## 5. 코루틴

- 진입점(WebAdapter, 리스너)부터 포트까지 **전부 `suspend fun`** 이다. `Mono`/`Flux`는 어댑터 내부에서만 쓰고 `awaitSingle()` 등으로 끝낸다.
- `GlobalScope` 금지. `runBlocking`은 §3.3의 리스너 경계 외에는 금지.
- 직접 `launch`/`async`로 병렬화하는 것은 어댑터 내부의 독립 I/O에만 쓴다(`coroutineScope { … }` 안에서). **레코드 처리 흐름에서 fire-and-forget 금지** (CLAUDE.md Kafka 규칙).
- 블로킹 라이브러리를 어쩔 수 없이 부를 때만 `withContext(Dispatchers.IO)`를 쓴다. 이벤트 루프 스레드를 막지 않는다.
- `catch (e: Exception)`으로 잡을 때는 **`CancellationException`을 다시 던진다.** 취소를 삼키지 않는다.
- MDC는 `MDCContext()`로 코루틴에 전파한다.

## 6. 예외 · 에러 처리

- 서비스 예외는 `shared`의 sealed `DomainException` 카테고리 중 하나를 상속한다. 예외가 생성자에서 `errorCode`와 메시지를 확정한다.
- `require` = 잘못된 인자(→ 400 계열), `check` = 있어서는 안 되는 상태(버그). 도메인 규칙 위반은 도메인 예외로 던진다.
- domain과 application에서 `Exception`/`Throwable`을 통째로 잡지 않는다. 잡는 곳은 어댑터 경계(인프라 오류 분류)와 전역 핸들러뿐이다.
- Kafka 처리에서 예외를 두 종류로 나눈다:
  - **재시도 불가**(계약 위반, 역직렬화 실패, 금액 ≤ 0) → `NonRetryable` 표식 예외 → 바로 DLT
  - **재시도 가능**(일시적 I/O) → 백오프 재시도. 인프라 장애가 길어지면 pause (DLT로 보내지 않는다)
- 예외 메시지와 에러 응답 메시지는 **한국어**로 쓴다. 식별자(`txnId` 등)를 포함하되 시크릿과 PII는 넣지 않는다.

## 7. 로깅

- `private val log = KotlinLogging.logger {}` (kotlin-logging). 파일 최상단, 클래스 밖에 둔다.
- 레벨: `ERROR` 사람이 봐야 하는 실패 / `WARN` 자동 복구되는 이상(재시도, 지연 도착 이벤트) / `INFO` 상태 전이(알림 발행, 케이스 생성, 파티션 pause/resume) / `DEBUG` 그 외.
- **거래마다 INFO를 남기지 않는다** (100 TPS면 로그가 폭주한다). 거래 단위 정보는 evaluation 테이블과 metric으로 남긴다.
- MDC 키: `txnId`, `userId`, `eventId`, `alertId`. 로그 메시지는 `"알림 발행 완료 alertId={} severity={}"`처럼 key=value를 함께 쓴다.
- 시크릿, webhook URL, 비밀번호, 토큰은 절대 로그에 남기지 않는다.

## 8. 설정

- 값 주입은 **`@ConfigurationProperties` + `data class`** 로만 한다. `@Value` 금지.
- 접두어는 `fds.*`다 (`fds.rules.amount`, `fds.db`, `fds.kafka.topics`). 생성자 바인딩, 필수 값에 기본값 없음, 검증은 `init { require }` 또는 `@Validated`.
- 룰 임계값은 코드 상수로 두지 않는다 (Config Server → `ruleSetVersion`).
- 서비스 yml에는 포트, DB, group-id만 둔다. 공통 설정은 `config-repo/application.yml`에 둔다.

## 9. 테스트 (Kotest + MockK)

### 9.1 도구와 스타일

- 기본 스펙은 **`FunSpec`** 이다. 시나리오가 길게 이어지는 UseCase 테스트만 `BehaviorSpec`(given/when/then)을 허용한다.
- 테스트 이름은 **한국어 문장**으로 쓴다: `test("평소 최대치의 5배 이상이고 FLOOR 이상이면 R-AMT-001이 걸린다")`.
- 단언은 Kotest matcher(`shouldBe`, `shouldThrow<…>`)를 쓴다. JUnit `assertEquals`와 섞지 않는다.
- 코루틴 테스트는 Kotest의 기본 코루틴 지원을 쓴다 (`runTest`를 따로 감싸지 않는다).
- Spring 통합 테스트는 `kotest-extensions-spring`을 쓴다. 꼭 필요한 곳(어댑터 배선, 설정 바인딩)에만 둔다.

### 9.2 레벨별 규칙

| 레벨 | 무엇을 | 어떻게 |
|---|---|---|
| domain | 룰 경계값, 불변식 | 순수 단위 테스트 + **kotest-property**: 예) "금액이 커지면 심각도는 떨어지지 않는다", "baseline 표본 순서를 섞어도 결과가 같다" |
| application | 처리 순서, 트랜잭션 경계, 멱등 | 포트는 **in-memory fake**를 우선 쓴다. 호출 **순서** 자체가 계약인 곳(F001 §8: 알림 발행 → 프로필 갱신 → ack)만 MockK `coVerifyOrder`로 검증한다 |
| adapter / persistence | 표 왕복, 쿼리 | embedded-postgres `TestDatabase.migrated("<svc>")` + `<Agg>TableTest` |
| adapter / redis·kafka | Lua 원자성, 직렬화, 리스너 ack | Testcontainers |
| contracts | 페이로드 JSON 호환 | 스냅샷 파일 비교 |
| architecture | 의존 방향, 금지 어노테이션 | Konsist |

- MockK는 `relaxed = true`를 쓰지 않는다. 쓰지 않을 호출까지 조용히 통과시키면 순서 검증이 무의미해진다.
- 테스트 데이터는 `<Model>Fixtures` `object`로 모으고 `testFixtures` 소스셋에 둔다. 기본값을 두고 필요한 필드만 `copy()`로 바꾼다.
- 시간과 난수는 고정한다 (`Clock.fixed`, seed). 테스트에 `Instant.now()`가 보이면 고친다.
- 테스트 파일 위치는 대상 클래스 패키지와 같게 두고, 이름은 `<대상>Test.kt`로 한다.

## 10. 주석 · 문서

- 주석은 **한국어**로 쓰고 **"왜"** 를 적는다. 코드를 다시 읽어 주는 주석은 쓰지 않는다.
- 설계 결정 때문에 생긴 코드에는 근거를 남긴다: `// ADR-0005: 프로필 갱신은 알림 발행 확정 뒤에만 (F001 §8)`.
- KDoc은 포트 인터페이스, contracts 페이로드, 공개 설정 프로퍼티에 쓴다. 구현 클래스에는 꼭 필요할 때만 쓴다.
- `TODO`에는 근거를 붙인다: `// TODO(M5): pending 자동 승격 정책 — F001 §4.2`. 근거 없는 TODO는 리뷰에서 반려한다.

## 11. 커밋

- `/commit` 커맨드를 따른다: `<type>[<scope>] : <한국어 요약>`, 모듈 단위 분리, `history/` 기록.
