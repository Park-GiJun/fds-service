# ADR-0015. 시뮬레이션 앱(fake-pg, traffic-bot)을 Rust로 만든다

- 상태: Superseded by [ADR-0016](0016-back-to-spring-for-simulation.md) · 2026-11-02 (이전: Accepted · 2026-11-01, 사용자 결정)
- 대체: [ADR-0013](0013-spring-hexagonal-for-simulation.md)의 Spring Boot + 헥사고날 결정과 그 미정 항목. FDS 바깥 경계와 Discord · 슬래시 명령 결정은 유지한다
- 관련: SIM001, ADR-0007, ADR-0008

## 맥락
fake-pg와 traffic-bot은 FDS 바깥 시스템이고, FDS와는 HTTP가 아니라 Kafka JSON 계약으로만 만난다. 그래서 FDS 스택을 따르지 않아도 경계가 깨지지 않는다.
사용자가 두 앱을 Rust로 만들기로 했다. fake-pg를 먼저 옮기고 봇은 나중에 정하는 안도 검토했으나, 사용자가 둘 다 옮기기로 정했다.

## 결정
- **fake-pg와 traffic-bot은 둘 다 Rust로 만든다.** 빌드는 Cargo이고 `sim-console`처럼 Gradle 밖이다.
- **동작 설계는 바뀌지 않는다.** SIM001 §2~§7(결제 API 계약, 원장, 승인–발행 정합성, 제어 API, 시나리오 실행, 정답 발행)을 그대로 구현한다. `infra/db/fake-pg`의 `payment_ledger` 마이그레이션도 그대로 쓴다.
- **경계와 운영 규칙도 그대로다.** Config Server에 붙지 않고, 설정은 env로 받는다. 포트(19320 · 19322), 환경변수 이름, 토픽, Discord 슬래시 명령(`DISCORD_BOT_TOKEN`, `DISCORD_GUILD_ID`)을 유지한다.
- **`libs/contracts`의 Kotlin 코드를 쓸 수 없으므로 페이로드를 Rust로 다시 정의한다.** 계약의 정본은 계속 contracts이고, Rust 쪽은 contracts의 스냅샷 파일과 비교하는 테스트로 맞춘다. 호환 규칙은 ADR-0007을 따른다.
- `libs/shared` · `libs/kernel`도 쓰지 않는다. ADR-0013의 Kafka 클라이언트 미정 항목은 아래 표로 닫는다. 봇 HTTP 클라이언트는 구현할 때 정한다.
- `quality-report`는 이 결정의 대상이 아니다. Kotlin CLI로 둔다.

### 구현 결정 (2026-11-01, 사용자 결정)
| 항목 | 결정 | 이유 · 기각한 대안 |
|---|---|---|
| 내부 구조 | 앱마다 **`domain` + `app` 크레이트**. `app`은 `application`(핸들러)과 `infrastructure`(web, kafka, db, discord)로 나눈다. 테스트 대역을 두지 않으므로 포트 trait도 두지 않고 핸들러가 구현을 바로 쓴다(2026-11-01, 사용자 결정). fake-pg의 파일 구조는 SIM001 §8.0에 있다 | Konsist를 쓸 수 없어 크레이트 경계로 의존 방향을 컴파일러가 강제한다. 기각: 앱당 크레이트 하나(리뷰로만 지킨다), Kotlin 헥사고날 그대로(앱 크기에 비해 코드가 많다) |
| 저장소 배치 | **`simulation/Cargo.toml` workspace 하나**. 계약은 공통 크레이트 `simulation/contracts`(`sim-contracts`)에 둔다 | 의존 버전과 계약 코드를 한 벌로 둔다. 기각: 루트 workspace, 앱마다 독립 |
| 웹 · 런타임 · DB | **`axum` + `tokio` + `sqlx`**. sqlx는 컴파일 시 DB가 필요한 매크로 대신 런타임 쿼리 함수를 쓴다. 테스트용 PostgreSQL은 두지 않는다(2026-11-01, 사용자 결정). 쿼리와 제약은 실제 DB에 띄워 curl로 확인한다 | 기각: `tokio-postgres`(풀 · 매핑을 직접 맞춘다), `actix-web` |
| Kafka 클라이언트 | **`rdkafka`**, `partitioner=murmur2_random`, `acks=all`, `enable.idempotence=true` | Java 클라이언트와 같은 키 → 파티션 매핑을 유지한다. C 라이브러리 빌드가 필요해 Windows 빌드를 가장 먼저 확인한다. **(2026-11-01 확인) `rdkafka` 0.39(librdkafka 2.12.1)는 `cmake-build` feature와 CMake로 Windows MSVC에서 빌드된다.** 기본 feature는 `configure` 실행이 실패한다(os error 193). 빌드 출력 경로가 길면 MSBuild `FTK1011`로 컴파일러 탐지가 실패한다. 평문 브로커라 `ssl`은 켜지 않는다. 기각: 순수 Rust 크레이트(idempotent producer가 필수 조건이다) |
| Discord 라이브러리 | **`serenity`** | 자료가 많고 슬래시 명령을 바로 쓸 수 있다. 기각: `twilight`(조립 코드가 늘어난다) |
| 코드 컨벤션 | `rustfmt`, `clippy -D warnings`, `tracing`, `thiserror`, 테스트 코드는 계약 스냅샷 비교(`simulation/contracts/tests/`)만 둔다(2026-11-01, 사용자 결정). 앱 동작은 띄워서 curl과 Discord로 확인한다. 소스 주석 금지, 금액 정수(`i64`), 시각 UTC, 시크릿 로그 금지를 승계한다 | 기각: 도구 기본만 강제 |
| 빌드 · 배포 | **`simulation/Dockerfile` 하나**, multi-stage + `ARG APP`. compose에 서비스로 넣는다 | 기각: 앱마다 Dockerfile, 구현 후로 미루기 |
| Kotlin 모듈 정리 | **Rust 구현을 시작하기 전에 지운다.** 코드는 git 히스토리(8c0109f 등)에서 참고한다 | 경로가 겹치지 않고 빌드 설정이 단순하다. 그동안 실행할 봇은 없다. 기각: 앱별로 대체된 뒤 지우기 |

### 미정
| 항목 | 제안 · 선택지 |
|---|---|
| Slack 연결 | SIM001 §5.6의 Bolt for Java 제안을 쓸 수 없다. Discord 다음에 순서와 함께 정한다 |
| CI | (2026-11-02) 홈서버 Jenkins(`ci-jenkins`)에 잡 `fds-service`를 둔다 (사용자 지시). 루트 `Jenkinsfile`은 지금 토픽 생성만 한다. 빌드 · 배포 단계는 Dockerfile과 `deploy/docker-compose.yml`을 만들 때 넣는다. TeamCity는 쓰지 않는다 |

## 대안
- **Spring Boot 유지 (ADR-0013)**: 저장소 스택이 하나로 남고 contracts를 그대로 쓴다. 사용자가 Rust를 택했다.
- **fake-pg만 Rust로 옮기기**: 범위가 좁아 위험이 작다. traffic-bot은 가상 시계 · seed 재현 · 대기열 · 제어 경로가 있어 더 크지만, 사용자가 둘 다 옮기기로 했다.

## 결과
- 앱당 메모리가 줄 것으로 기대한다. `mem_limit` 512m(ADR-0008)는 실제 측정 후에 고친다.
- 계약을 두 언어로 관리한다. 스냅샷 비교 테스트가 없으면 어긋남이 런타임까지 간다.
- Pinpoint agent는 JVM용이라 두 앱에 붙일 수 없다. trace는 FDS 소비자에서 시작하고, 상관관계는 `txnId`로 잇는다.
- Konsist, ktlint, Kotest, 공용 Dockerfile을 적용할 수 없어 별도 규칙이 필요하다.
- traffic-bot의 Kotlin domain 모델과 `/echo` 구현(8c0109f)은 Rust 구현으로 대체된다. 종단 확인 1단계도 Rust 구현에서 다시 확인한다.
- 시뮬레이션 앱의 세 번째 재작성이다. 종단 확인과 detection · alert 구현은 그만큼 늦어진다.
