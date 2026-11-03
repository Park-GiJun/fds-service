# ADR-0016. 시뮬레이션 앱(fake-pg, traffic-bot)을 다시 Spring Boot + 헥사고날로

- 상태: Accepted · 2026-11-02 (사용자 결정)
- 대체: [ADR-0015](0015-rust-for-simulation.md)의 Rust 결정 전체. [ADR-0013](0013-spring-hexagonal-for-simulation.md)을 다시 유효하게 한다
- 관련: SIM001, ADR-0007, ADR-0008

## 맥락
ADR-0015로 두 앱을 Rust로 옮겨 fake-pg `POST /v1/payments`까지 구현했다.
사용자가 포트폴리오 관점에서 Kotlin + Spring Boot 단일 스택으로 가기로 했다. 저장소 스택을 하나로 두면 contracts와 공통 규칙도 그대로 쓸 수 있다.

## 결정
- **fake-pg와 traffic-bot은 ADR-0013대로 Spring Boot 4.1(WebFlux) + 코루틴 + 헥사고날로 만든다.** ADR-0013의 미정 항목(`libs/shared` 사용, Kafka 클라이언트, 봇 HTTP 클라이언트)은 그대로 구현 전에 정한다. (2026-11-03 ADR-0013 "구현 스택"에서 정했다: shared 사용 · spring-kafka · `@HttpExchange`)
- **코드는 Rust 전환 직전 커밋 `26fbf19`로 복원한다.** traffic-bot은 Discord `/echo`(JDA)와 domain 모델(`Persona` · `PersonaSpecModel` · `RunSpecModel` · `RunStatus` · `EligibilityRule`)까지, fake-pg는 빈 골격이다.
- **히스토리는 지우지 않는다.** reset이나 force push 없이 앞으로 가는 커밋으로 되돌린다. Rust 코드는 `a45a07c`에서 볼 수 있다.
- **코드는 다시 사용자가 쓴다.** ADR-0015 이후의 "Rust 코드는 Claude가 작성한다" 예외는 없어졌다.
- **Rust 시기에 정한 것 중 Rust와 무관한 결정은 유지한다.** fake-pg 인위적 0.1% 장애 제거, `DECLINED` 미구현, 봇 제어 화면의 `lab-server` 이전과 공개 경로 미결정(SIM001 §5.2), Kafka 4.4.0 · 토픽 재생성 · 메모리 변화(ADR-0008), Jenkins 잡.
- **테스트 규칙은 CLAUDE.md와 코드 컨벤션으로 돌아간다.** ADR-0015의 "테스트 코드는 스냅샷 비교만, 포트 trait 없음"은 함께 없어진다.

## 대안
- **`git reset --hard 26fbf19` 후 force push**: 히스토리가 깔끔해 보이지만 이미 push한 커밋과 Rust와 무관한 문서 · Jenkinsfile 변경까지 사라진다.
- **Rust 유지**: fake-pg 구현과 실제 DB · 브로커 확인이 끝나 있어 진행은 가장 빠르다. 사용자가 단일 스택을 택했다.
- **fake-pg만 Rust로 유지**: 스택이 두 벌로 남아 전환 이유가 해결되지 않는다.

## 결과
- fake-pg를 처음부터 다시 구현해야 한다. SIM001 §2.4 · §6 동작 설계와 `infra/db/fake-pg/V1__payment_ledger.sql`은 그대로 쓴다.
- traffic-bot의 `SimulationClock` · `RunRandom` · `IdempotencyKeys`는 `26fbf19`에 없다. Kotlin 구현은 `dcadef0`에서 참고한다. web 서버(`echo` · `runs/current`)도 없어져, `lab-server` FDS 탭은 봇을 다시 만들 때까지 연결할 대상이 없다.
- 시뮬레이션 앱의 네 번째 구현이다. 종단 확인과 detection · alert 구현은 그만큼 더 늦어진다.
- JVM이 다시 두 개 늘어 메모리 예산(ADR-0008)에 포함해 계산한다. Pinpoint agent는 두 앱에도 붙일 수 있다.
