# ADR-0015. 시뮬레이션 앱(fake-pg, traffic-bot)을 Rust로 만든다

- 상태: Accepted · 2026-11-01 (사용자 결정)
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
- `libs/shared` · `libs/kernel`도 쓰지 않는다. ADR-0013의 미정 항목(`libs/shared` 사용, Kafka 클라이언트, 봇 HTTP 클라이언트)은 아래 표로 옮긴다.
- `quality-report`는 이 결정의 대상이 아니다. Kotlin CLI로 둔다.

### 미정 (구현 전에 정한다)
| 항목 | 제안 · 선택지 |
|---|---|
| 내부 구조 | 제안: 헥사고날 유지 (포트 = trait). 레이어만 나누는 단순 구조도 가능 |
| 저장소 배치 | Cargo workspace 하나(`simulation/`) / 앱마다 독립 |
| 웹 · 런타임 · DB | 제안: `axum` + `tokio` + `sqlx` |
| Kafka 클라이언트 | 제안: `rdkafka`. C 라이브러리 빌드가 필요해 Windows에서 먼저 확인한다. 기본 파티셔너가 Java 클라이언트와 달라 `partitioner=murmur2_random`으로 맞추는 것을 제안한다 |
| Discord 라이브러리 | JDA를 쓸 수 없다. `serenity` / `twilight` 중 정한다 |
| Slack 연결 | SIM001 §5.6의 Bolt for Java 제안을 쓸 수 없다. Slack 순서와 함께 다시 정한다 |
| 코드 컨벤션 | 포매터 · 린터 · 테스트 · 로깅 규칙. `rustfmt` + `clippy`가 출발점이다 |
| 빌드 · 배포 | Rust용 Dockerfile, CI(`teamcity.toml` 관련 여부 포함), 로컬 compose 연결 |
| Kotlin 모듈 정리 | `simulation/{fake-pg,traffic-bot}`의 Gradle 모듈 · JDA · settings 등록을 언제 지울지 |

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
