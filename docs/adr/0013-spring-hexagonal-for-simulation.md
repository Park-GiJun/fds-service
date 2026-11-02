# ADR-0013. 시뮬레이션 앱(fake-pg, traffic-bot)도 Spring Boot + 헥사고날로

- 상태: Accepted · 2026-10-27 (사용자 결정). 2026-11-01 ADR-0015로 대체됐다가 2026-11-02 [ADR-0016](0016-back-to-spring-for-simulation.md)으로 다시 유효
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

### 미정 (구현 전에 정한다)
| 항목 | 선택지 |
|---|---|
| `libs/shared` 사용 | 쓰지 않는다(경계 유지, 트랜잭션 헬퍼를 앱 안에) / 쓴다(`TransactionPort` · Kafka 기반 재사용) |
| Kafka 클라이언트 | spring-kafka(ADR-0009와 같게) / 순수 `kafka-clients` |
| 봇 HTTP 클라이언트 | `WebClient` / `@HttpExchange` |

## 대안
- **Ktor 유지 (ADR-0002)**: 경량 코루틴 앱이라는 장점이 있지만, 구조·스택이 두 벌로 남는다.
- **Spring Boot로 바꾸되 SIM001 §8의 가벼운 레이어 유지**: 프레임워크는 하나가 되지만 구조가 여전히 두 가지다.

## 결과
- 시뮬레이션 앱도 FDS 서비스와 같은 규칙으로 작성·리뷰한다. Konsist 등 구조 검사를 같이 적용할 수 있다.
- 앱이 커진다. Spring 컨텍스트라 기동 시간과 메모리가 Ktor보다 크다. `mem_limit` 512m(ADR-0008)이 충분한지 첫 기동 때 확인한다.
- `fds.ktor-app` 플러그인과 버전 카탈로그의 Ktor 항목은 쓰는 곳이 없어졌다. 따로 정리한다.
- fake-pg에서 끝냈던 구현(M0 계획 §10)을 새 구조로 다시 만든다. 지운 코드는 git 히스토리(`c3cd0cd` 이전)에 남아 있다.
- `infra/db/fake-pg`의 `payment_ledger` 마이그레이션은 그대로 쓴다.
