# ADR-0013. 시뮬레이션 앱(fake-pg, traffic-bot)도 Spring Boot + 헥사고날로

- 상태: Accepted · 2026-10-27 (사용자 결정). 2026-11-01 ADR-0015로 대체됐다가 2026-11-02 [ADR-0016](0016-back-to-spring-for-simulation.md)으로 다시 유효. 2026-11-03 미정이던 구현 스택 확정
- 대체: [ADR-0002](0002-ktor-for-simulation.md)의 Ktor 결정과 2026-10-18 결과(contracts만 의존, `kafka-clients`, HOCON). ADR-0002의 콘솔 개정(2026-10-20)은 그대로 유효하다
- 관련: SIM001 §8, ADR-0001, ADR-0008

## 맥락
ADR-0002는 fake-pg와 traffic-bot을 Ktor로, SIM001 §8은 헥사고날 없이 레이어만 나눈 구조로 정했다.
그 결과 저장소에 앱 구조가 두 가지(FDS 서비스의 헥사고날 + CQRS, 시뮬레이션 앱의 MVC식 레이어)와 프레임워크 두 벌(Spring Boot, Ktor)이 생겼다.
사용자가 시뮬레이션 앱도 FDS 서비스와 같은 스택·구조로 다시 만들기로 했다.

## 결정
- **fake-pg와 traffic-bot은 Spring Boot 4.1(WebFlux) + 코루틴(`suspend`)으로 만든다.** convention plugin은 `fds.spring-service`(app)와 `fds.domain`(domain)이다.
- **구조는 FDS 서비스와 같은 헥사고날이다.** 모듈은 `simulation/<app>/{domain,app}`, 패키지는 CLAUDE.md "서비스 내부 구조"를 그대로 따른다(패키지 루트 `com.gijun.fds.fakepg` · `com.gijun.fds.trafficbot`). 포트 · UseCase · Command/Result DTO · `<Name>WebAdapter`도 같은 규칙이다.
- **FDS 바깥 시스템이라는 경계는 그대로다.** Config Server에 붙이지 않는다(Eureka는 ADR-0014로 아예 없앴다). 설정은 앱의 `application.yml` + env다. FDS 서비스는 두 앱을 HTTP로 호출하지 않는다. 포트(19320 · 19322)와 `mem_limit`(ADR-0008)도 그대로다.
- Ktor 구현(fake-pg 원장 · 발행 · 결제 흐름, traffic-bot 진입점 · `FakePgClient`)은 지우고 골격만 남겼다. 동작 설계(SIM001 §2~§7: 결제 API 계약, 원장, 승인–발행 정합성, 제어 API, 정답 발행)는 바뀌지 않는다.
- (2026-10-27) **봇 제어의 첫 클라이언트는 Discord다** (SIM001 §5.5). traffic-bot의 inbound adapter `infrastructure/adapter/inbound/discord`에 두고, 라이브러리는 **JDA**, 명령은 **슬래시 명령**이다. 토큰은 env `DISCORD_BOT_TOKEN`. `sim-console`은 그다음에 붙인다
- (2026-10-30) **봇 입력 경로는 콘솔 · Discord · Slack 셋이고, 모두 같은 UseCase를 부르는 inbound adapter다** (SIM001 §5.5 · §5.6). Slack 어댑터는 `infrastructure/adapter/inbound/slack`이고, 연결 방식 · 라이브러리는 미정이다

### 구현 스택 (2026-11-03, 사용자 결정)
이전에 "미정"이던 세 항목이다. 셋은 서로 묶여 있다: `libs/shared`의 `KafkaTopicVerifier`는 `KafkaAdmin`이 필요해서 shared를 쓰면 spring-kafka가 따라온다.

| 항목 | 결정 | 이유 | 기각 |
|---|---|---|---|
| `libs/shared` 사용 | **fake-pg · traffic-bot 둘 다 쓴다.** 단 `fds-common.yml`은 `spring.config.import`하지 않는다. Kafka 설정은 앱의 `application.yml`에 두고 JSON은 contracts의 `ContractJson`으로 맞춘다 | fake-pg 원장(SIM001 §6.1)에 `TransactionPort` · `ConstraintViolations` · testFixtures `TestDatabase`가 그대로 필요하다. 두 앱 모두 기동 시 토픽 파티션 검증(ADR-0008)을 `KafkaTopicVerifier`로 받는다. shared는 도메인 지식이 없는 기술 공통이라 "FDS 바깥" 경계(FDS가 두 앱을 부르지 않는다)를 넘지 않는다 | 쓰지 않는다: 같은 헬퍼를 fake-pg 안에 다시 만들게 된다 |
| Kafka 클라이언트 | **spring-kafka** (ADR-0009와 같다). 발행은 `KafkaTemplate.send()`의 ack를 기다린다. 레코드 timestamp는 지정하지 않는다 (SIM001 §2.5) | 두 앱은 발행만 한다. Boot 자동 설정 · `KafkaAdmin` · FDS와 같은 스택을 그대로 쓴다 | 순수 `kafka-clients`: 가볍지만 설정 · 수명 주기 · 토픽 검증을 직접 만들어야 한다 (ADR-0002 시절 결정) |
| 봇 HTTP 클라이언트 (traffic-bot → fake-pg) | **`@HttpExchange` 인터페이스(`suspend fun`)** 를 timeout을 명시한 `WebClient`로 만든다. 주소는 설정으로 받는다 | FDS 조회 클라이언트(ADR-0003)와 같은 모양이다. 200 · 400 · 422 · 503 분기와 503 재시도는 outbound adapter가 결과 타입으로 바꾼다 | `WebClient` 직접: 상태 분기는 조금 쉽지만 저장소에서 이 한 곳만 모양이 달라진다 |

- shared의 `GlobalExceptionHandler`가 붙으므로 두 앱의 오류 응답도 `{data, error}` 형식이다. 봇은 fake-pg 오류를 이 형식으로 읽는다.
- shared의 MANUAL ack · DLT 에러 핸들러는 리스너가 없어서 두 앱에 영향이 없다.
- **봇 → fake-pg의 `POST /v1/payments`는 CLAUDE.md 규칙 1과 ADR-0003("동기 HTTP는 조회에만")의 대상이 아니다.** 그 규칙은 FDS 서비스끼리의 약속이다. 봇과 fake-pg는 FDS 바깥 시스템이고, 이 호출은 가맹점이 PG에 결제를 요청하는 것을 흉내 낸다 (SIM001 §6.1).

## 대안
- **Ktor 유지 (ADR-0002)**: 경량 코루틴 앱이라는 장점이 있지만, 구조·스택이 두 벌로 남는다.
- **Spring Boot로 바꾸되 SIM001 §8의 가벼운 레이어 유지**: 프레임워크는 하나가 되지만 구조가 여전히 두 가지다.

## 결과
- 시뮬레이션 앱도 FDS 서비스와 같은 규칙으로 작성·리뷰한다. Konsist 등 구조 검사를 같이 적용할 수 있다.
- 앱이 커진다. Spring 컨텍스트라 기동 시간과 메모리가 Ktor보다 크다. `mem_limit` 512m(ADR-0008)이 충분한지 첫 기동 때 확인한다.
- `fds.ktor-app` 플러그인과 버전 카탈로그의 Ktor 항목은 쓰는 곳이 없어졌다. 따로 정리한다.
- fake-pg에서 끝냈던 구현(M0 계획 §10)을 새 구조로 다시 만든다. 지운 코드는 git 히스토리(`c3cd0cd` 이전)에 남아 있다.
- `infra/db/fake-pg`의 `payment_ledger` 마이그레이션은 그대로 쓴다.
