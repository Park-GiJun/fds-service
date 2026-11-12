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
| 그 외 | - | 위에 적지 않은 것은 lab-server와 같다 (`Model` 접미사, 핸들러 `@Service`, `TransactionPort`, 묶음 파일 …) |

---

## 1. 포매팅 · 정적 검사

- **ktlint**를 Spotless로 붙인다. `build-logic`의 `fds.kotlin` convention plugin에서 모든 모듈에 적용한다.
  - `./gradlew spotlessApply`로 자동 수정하고, `check`에 `spotlessCheck`를 건다 (CI·커밋 전에 실패하면 고친다).
- 스타일은 **`ktlint_official`**. 최대 줄 길이 140, 들여쓰기 4칸, 와일드카드 import 금지, **trailing comma 사용**(선언·호출 모두).
- ktlint `filename` 규칙은 끈다(`ktlint_standard_filename = disabled`). 묶음 파일(`<Agg>Commands.kt` · `<Agg>Results.kt` · `<Agg>CommandUseCases.kt`, naming §2.2)은 클래스가 하나일 때도 묶음 이름을 쓴다.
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
ktlint_standard_filename = disabled

[*.{yml,yaml,json,md,sql}]
indent_size = 2

[*.md]
trim_trailing_whitespace = false
```

- IntelliJ는 `.editorconfig`를 따르게 두고, 별도 code style 설정을 커밋하지 않는다 (`.idea/`는 미추적).

## 2. 네이밍

네이밍(패키지, 클래스, 파일, 함수, DB, 토픽, Redis 키, API, 설정, 지표, 식별자 형식)과 **도메인 용어집**은 [naming-convention.md](naming-convention.md)가 정본이다.
이 문서에는 다시 적지 않는다.

## 3. 레이어별 규칙

### 3.1 domain (앱 모듈 안 패키지, 순수 Kotlin)

- 의존은 Kotlin 표준 라이브러리, `libs/kernel`(예외 카테고리), `libs/contracts`의 값 타입, 같은 앱의 `shared/domain/exception`(에러코드 · 앱 예외)뿐이다. **Spring · Exposed · Kafka · Jackson import 금지**(Konsist, ADR-0019). `libs/shared`와 같은 앱의 `application` · `infrastructure` · `shared/infrastructure` · `shared/web`은 import하지 않는다.
- 모델은 **불변 `data class`** 다. 상태 변경은 `copy()`나 의미 있는 메서드(`fun markPending(): EvaluationModel`)로 새 인스턴스를 돌려준다. `var` 금지.
- 저장 전 식별자가 없는 모델은 `id: Long?`(lab 방식)으로 둔다. 자연 키가 있으면(`TxnId`) 그것을 식별자로 쓴다.
- 불변식은 **값 객체의 `init { require(...) }`** 에서 지킨다. 생성 경로가 여러 개면 `companion object { fun of(raw): X }`를 둔다.
- 도메인 서비스는 상태 없는 클래스(또는 `object`)다. **I/O · 시계 · 난수를 직접 부르지 않는다.** 필요하면 인자(`Clock`, `now: Instant`, `Random`)로 받는다.
  - **여러 요청이 같이 쓰는 빈에 넣는 `Random`은 `Random.Default`다.** seed를 넣은 `Random(seed)`(XorWow)는 스레드 안전하지 않으므로 테스트에서만 쓴다 (`TxnIdGenerator` · `UuidV7Generator`). 실행마다 재현해야 하는 난수(traffic-bot `RunRandom`, SIM001 §8.2)는 공유하지 않고 사용자별로 파생한다.
- 탐지 룰은 순수 함수다: `fun evaluate(txn, snapshot, ruleSet): EvaluationModel` (판정 `Decision`·심각도·적중 룰·baseline snapshot을 담는다) (CLAUDE.md 불변식 6).
- 결과가 여러 갈래면 `sealed interface`로 표현하고, `when`은 `else` 없이 전부 나열한다.

### 3.2 application

- 핸들러에만 **`@Service`** 를 붙인다 (lab과 동일). 그 밖의 Spring 어노테이션(`@Transactional`, `@Value`, `@Component` 등)은 application에 두지 않는다.
- 트랜잭션은 핸들러가 **`TransactionPort.write { }` / `read { }`** 로 연다. 어댑터는 열지 않는다.
- 한 핸들러가 command UseCase와 query UseCase를 함께 구현하지 않는다.
- 핸들러가 하는 일은 **순서 조립**이다: 포트로 읽고 → 도메인에 판단을 맡기고 → 포트로 쓴다. 비즈니스 판단(`if amount > …`)은 domain으로 내린다.
- 아웃바운드 포트는 애그리거트마다 **Command / Query로 나눈다** (lab 방식): `SpendingProfileCommandCachePort`, `SpendingProfileQueryCachePort`.
- 포트 시그니처에는 domain 타입과 contracts 값 타입만 쓴다. `ResultRow`, `ConsumerRecord`, `ServerWebExchange`가 보이면 위반이다. 이 규칙은 인프라 타입을 막는 것이다. 포트의 결과 갈래를 나타내려고 application이 정의한 sealed 결과 타입(예: `LedgerAppendResult`)은 포트 파일에 함께 두고 써도 된다.
- 결과 DTO는 도메인 모델을 그대로 노출하지 않는다. `companion object { fun from(model): XxxResult }`로 매핑한다.

### 3.3 infrastructure

- **WebAdapter**: HTTP를 벗겨 커맨드/쿼리로 바꾸고, UseCase를 부르고, 결과를 응답 DTO로 감싼다. 그 밖의 판단은 하지 않는다. 주입받는 것은 UseCase 인터페이스뿐이다.
  - 요청 DTO는 `fun toCommand(...)` / `toQuery(...)`, 응답 DTO는 `companion object { fun from(result) }`.
- **Kafka 리스너**: 페이로드를 역직렬화해 커맨드로 바꾸고 UseCase를 부른다. ack 규칙과 순서 규칙은 ADR-0009와 CLAUDE.md "Kafka 규칙"을 따른다.
  - 리스너는 **일반 함수**다 (`suspend` 금지, M0 S3 결과 · ADR-0009). 메서드 안에서만 `runBlocking(MDCContext()) { … }`로 UseCase 를 부르고, 끝난 뒤 `ack.acknowledge()` 한다. 이 경계를 application으로 내리지 않는다.
- **Table**: `object <Agg>Table : Table("snake_case")`이고, 컬럼은 `infra/db/<svc>/` DDL과 **이름·순서를 그대로** 맞춘다. `toModel(row)`와 `assign(statement, model)`을 같이 둔다. `IdTable`과 DAO는 쓰지 않는다.
- **PortAdapters**: 한 파일에 그 애그리거트·인프라의 Command/Query 어댑터를 함께 둔다. `@Component`.
- **트랜잭션 안에서 제약 위반 예외를 잡아 삼키지 않는다.** PostgreSQL은 위반 뒤 그 트랜잭션을 aborted로 둔다. 그래서 `write { }`가 끝날 때 커밋이 실패하고, r2dbc-postgresql은 제약 이름 없는 `PostgresqlRollbackException`을 던진다. 같은 트랜잭션에서 앞서 쓴 것도 함께 롤백된다.
  - 경합이 정상 갈래(예: 멱등 추가)면 위반을 일으키지 말고 `insertIgnore`(`ON CONFLICT DO NOTHING`)로 넣고 `insertedCount`로 판별한다 (SIM001 §8.1).
  - 위반 자체를 판별해야 하면 예외를 `write { }` 밖으로 내보낸다. 받은 쪽이 `ConstraintViolations.nameOf(e)`로 제약 이름을 꺼낸다. `write { }` 밖으로 나온 예외에는 제약 이름이 남아 있다.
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

- 진입점(WebAdapter)부터 포트까지 **전부 `suspend fun`** 이다. Kafka 리스너만 일반 함수 + `runBlocking` 경계다 (§3.3). `Mono`/`Flux`는 어댑터 내부에서만 쓰고 `awaitSingle()` 등으로 끝낸다.
- `GlobalScope` 금지. `runBlocking`은 §3.3의 리스너 경계 외에는 금지.
- 직접 `launch`/`async`로 병렬화하는 것은 어댑터 내부의 독립 I/O에만 쓴다(`coroutineScope { … }` 안에서). **레코드 처리 흐름에서 fire-and-forget 금지** (CLAUDE.md Kafka 규칙).
- 블로킹 라이브러리를 어쩔 수 없이 부를 때만 `withContext(Dispatchers.IO)`를 쓴다. 이벤트 루프 스레드를 막지 않는다.
- `catch (e: Exception)`으로 잡을 때는 **`CancellationException`을 다시 던진다.** 취소를 삼키지 않는다.
- MDC는 `MDCContext()`로 코루틴에 전파한다.

## 6. 예외 · 에러 처리

- 서비스 예외는 `libs/kernel`의 sealed `DomainException` 카테고리 중 하나를 상속한다. 도메인 예외(`domain/<agg>/exception/`)도 같다 — 그래서 카테고리는 domain 이 의존할 수 있는 순수 모듈(kernel)에 둔다. 예외가 생성자에서 `errorCode`와 메시지를 확정한다.
- 요청 입력 검증 실패는 `ValidationException`을 상속한 앱 예외(400)로 domain이 직접 던진다. `require` = 불변식 · 설정 같은 잘못된 인자(버그, 500), `check` = 있어서는 안 되는 상태(버그). 도메인 규칙 위반은 도메인 예외로 던진다.
- 본문 · 헤더 · 파라미터 형식 오류(`ServerWebInputException`)는 `libs/shared` `GlobalExceptionHandler`가 400 `INVALID_REQUEST`(고정 문구)로 바꾼다. 서비스가 자기 에러코드로 내야 하면 그 WebAdapter 안의 `@ExceptionHandler`로 덮는다 (fake-pg `PaymentWebAdapter`, SIM001 §8.1).
- domain과 application에서 `Exception`/`Throwable`을 통째로 잡지 않는다. 잡는 곳은 어댑터 경계(인프라 오류 분류)와 전역 핸들러뿐이다.
- Kafka 처리에서 예외를 두 종류로 나눈다:
  - **재시도 불가**(계약 위반, 역직렬화 실패, 금액 ≤ 0) → `NonRetryable` 표식 예외 → 바로 DLT
  - **재시도 가능**(일시적 I/O) → 백오프 재시도. 인프라 장애가 길어지면 pause (DLT로 보내지 않는다)
- 예외 메시지, 에러 응답 메시지, 로그 메시지는 **한국어**로 쓴다 (`require` · `check` 포함). 식별자(`txnId` 등)를 포함하되 시크릿과 PII는 넣지 않는다.

## 7. 로깅

- `private val log = KotlinLogging.logger {}` (kotlin-logging). 파일 최상단, 클래스 밖에 둔다.
- 레벨: `ERROR` 사람이 봐야 하는 실패 / `WARN` 자동 복구되는 이상(재시도, 지연 도착 이벤트) / `INFO` 상태 전이(알림 발행, 케이스 생성, 파티션 pause/resume) / `DEBUG` 그 외.
- **거래마다 INFO를 남기지 않는다** (100 TPS면 로그가 폭주한다). 거래 단위 정보는 evaluation 테이블과 metric으로 남긴다.
- MDC 키: `txnId`, `userId`, `eventId`, `alertId`, `caseId`, `idempotencyKey` (naming §9). 로그 메시지는 `"알림 발행 완료 alertId={} severity={}"`처럼 key=value를 함께 쓴다.
- 시크릿, webhook URL, 비밀번호, 토큰은 절대 로그에 남기지 않는다.
- (2026-11-07, ADR-0018) 로그는 **stdout JSON**(Boot structured logging)으로만 낸다. 파일 appender · Loki appender를 두지 않는다. lab-server Alloy가 컨테이너 로그를 Loki로 모은다.
- `traceId` · `spanId`는 Micrometer Tracing이 MDC에 넣는다. 직접 만들거나 덮어쓰지 않는다. trace를 다룰 일(observation 열기)은 inbound adapter와 설정에서만 하고, application · domain은 tracing API를 import하지 않는다.
- HTTP가 아닌 입구(Discord 등)에서 연 observation은 `withContext(TraceIds.coroutineContextOf(observation)) { … }`로 잇는다. scope를 열어 둔 채 suspend하지 않는다(재개되는 스레드가 달라 ThreadLocal이 어긋난다). HTTP suspend 핸들러는 Spring 7이 MDC를 이어 준다.

## 8. 설정

- 값 주입은 **`@ConfigurationProperties` + `data class`** 로만 한다. `@Value` 금지.
- 접두어는 `fds.*`다 (`fds.rules.amount`, `fds.db`, `fds.kafka.topics`). 생성자 바인딩, 필수 값에 기본값 없음, 검증은 `init { require }` 또는 `@Validated`.
- 룰 임계값은 코드 상수로 두지 않는다 (detection `application.yml` → `ruleSetVersion`).
- 서비스 yml에는 포트, DB, group-id만 둔다. 공통 설정은 `libs/shared`의 `fds-common.yml`에 둔다 (ADR-0017).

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
| adapter / redis·kafka | Redisson 원자 배치(중간 실패 시 전부 미반영), 직렬화, 리스너 ack | Testcontainers |
| contracts | 페이로드 JSON 호환 | 스냅샷 파일 비교 |
| architecture | 의존 방향, 금지 어노테이션 | Konsist |

- MockK는 `relaxed = true`를 쓰지 않는다. 쓰지 않을 호출까지 조용히 통과시키면 순서 검증이 무의미해진다.
- 테스트 데이터는 `<Model>Fixtures` `object`로 모은다. 앱 안에서만 쓰면 `src/test`에, 다른 모듈이 쓰면(`libs/shared`의 `TestDatabase`) `testFixtures` 소스셋에 둔다. 기본값을 두고 필요한 필드만 `copy()`로 바꾼다.
- 시간과 난수는 고정한다 (`Clock.fixed`, seed). 테스트에 `Instant.now()`가 보이면 고친다.
- 테스트 파일 위치는 대상 클래스 패키지와 같게 두고, 이름은 `<대상>Test.kt`로 한다.

## 10. 주석 · 문서

- **소스(`*.kt`, `*.kts`)에 주석을 쓰지 않는다** (2026-10-25 결정). 줄 주석, 블록 주석, KDoc, `TODO` 모두 해당한다. 리뷰에서 반려한다.
- 코드로 드러나지 않는 "왜"(설계 근거, ADR·F001 참조)는 이름과 구조로 드러내고, 그래도 남는 것은 `docs/`(ADR · design · plan)에 적는다.
- 남은 일은 `TODO` 대신 `docs/plan/` 체크리스트에 적는다.
- 예외: ktlint·컴파일러가 요구하는 지시자(`// ktlint-disable` 등)가 필요해지면 그 줄만 허용한다. 지금은 없다.

## 11. 커밋

- `/commit` 커맨드를 따른다: `<type>[<scope>] : <한국어 요약>`, 모듈 단위 분리, `history/` 기록.
