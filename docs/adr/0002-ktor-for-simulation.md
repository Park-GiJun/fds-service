# ADR-0002. Ktor는 시뮬레이션 영역에만 사용

- 상태: **Superseded** by [ADR-0013](0013-spring-hexagonal-for-simulation.md) (2026-10-27: Ktor 결정과 2026-10-18 결과). 콘솔 개정(2026-10-20)은 유효하다 · Accepted 2026-10-16 · 개정 2026-10-20 (시뮬레이션 콘솔) · 2026-10-23 (fake-pg 장애 주입 제거)

## 맥락
스택에 Spring Boot와 Ktor가 둘 다 들어 있다. 같은 역할의 서비스를 두 프레임워크로 나눠 만들면 설정, 디스커버리, 관측성이 전부 두 벌이 된다.
거래 데이터는 전부 봇이 만들고, 봇이 호출할 가짜 결제 서버도 필요하다.

## 결정
- `traffic-bot`: Ktor server(제어 API) + Ktor client + 코루틴 기반 스케줄러. 수천 명의 가상 사용자를 코루틴으로 돌린다.
- `fake-pg`: Ktor server. 승인 처리 후 Kafka에 `payment.transaction.authorized.v1`을 발행한다. ~~지연·실패 주입 옵션을 둔다.~~ (2026-10-23 제거: 장애 주입을 두지 않는다, SIM001 §6.2)
- 두 서비스는 **FDS 바깥 시스템**으로 보고 Eureka/Config Server에 붙이지 않는다. 설정은 HOCON/env로 한다.

## 대안
- 봇/PG도 Spring Boot로: 일관성은 좋지만, 경량 코루틴 앱을 만든다는 Ktor 사용 목적이 사라진다.
- FDS 핵심 서비스 일부를 Ktor로: Spring Cloud 생태계(Eureka, Config, LoadBalancer)를 직접 붙여야 해서 비용이 크다.

## 결과
- "외부 결제사 ↔ FDS" 경계가 기술 스택 단위에서도 분리된다.
- Pinpoint trace가 Ktor 구간에서 끊길 수 있다 → `txnId` 상관관계 로그로 보완한다.
- (2026-10-18 추가) 두 앱은 **`libs/contracts`에만 의존하고 `libs/shared`는 쓰지 않는다.** 바깥 시스템이 FDS 내부 기술 공통을 가져다 쓰면 경계가 흐려진다. shared는 Spring 의존이기도 하다.
  - DB(fake-pg): Exposed R2DBC를 직접 쓰고, 트랜잭션 헬퍼는 앱 안에 작게 둔다.
  - Kafka: 순수 `kafka-clients` producer, 설정은 HOCON. "Kafka 설정은 `config-repo/application.yml` 한 곳" 규칙은 Config Server에 붙는 FDS 서비스에만 적용되고, 이 두 앱은 예외다.
  - JSON: contracts의 `ContractJson`으로 직렬화해서 FDS와 규칙이 어긋나지 않게 한다 (ADR-0007).

## 개정 (2026-10-20): 시뮬레이션 콘솔은 React SPA

### 맥락
봇을 시작·정지하고 rate를 바꾸고 이상 거래를 주입하는 일을 curl로 하면 번거롭고, 진행 상황도 한눈에 보이지 않는다. 시각적으로 간단하게 돌릴 화면이 필요하다.

### 결정
- 새 모듈 **`simulation/sim-console`**: React + Vite + TypeScript SPA. **traffic-bot 제어 API(SIM001 §5.1)의 클라이언트일 뿐**이고 상태를 갖지 않는다. 봇 엔진은 홈서버의 헤드리스 서버(2026-10-27부터 Spring Boot, ADR-0013)에서 돈다.
- 콘솔은 사용자 PC에서 Vite dev 서버로 띄운다. Vite 프록시가 `/api/sim/*`를 SSH 터널(→ 봇 19322)로 넘기므로 봇에 CORS를 열지 않고, 홈서버에 배포할 것도 없다 (SIM001 §5.2 · §5.4).
- Gradle 빌드에 넣지 않는다. npm 프로젝트로 따로 빌드·실행한다.
- 제어 API가 콘솔의 유일한 계약이다. 그래서 품질 실행(SIM001 §7)은 콘솔 없이 curl이나 스크립트로 같은 seed를 재현할 수 있다.

### 기각한 대안
- **KMP(Compose Multiplatform Desktop)로 봇 GUI**: 화면 하나에 비해 빌드·런타임이 무겁다.
- **Nest 등 백엔드(BFF)를 하나 더 두기**: 제어 API를 그대로 중계할 뿐인 서버가 생기고, N100 메모리 예산(ADR-0008)만 쓴다.
- **봇 엔진을 GUI 앱 안에 넣어 PC에서 돌리기**: PC에서 fake-pg와 Kafka에 직접 붙어야 해서 "호스트에 노출하는 포트는 gateway뿐" 규칙(ADR-0008)과 충돌한다. PC가 꺼지거나 절전에 들어가면 실행이 멈춘다 (90일 따라잡기는 1시간 이상 걸릴 수 있다).

### 결과
- 저장소에 Kotlin이 아닌 모듈이 처음 생긴다. `node_modules`와 빌드 결과물은 추적하지 않는다.
- 콘솔을 홈서버에서도 띄우고 싶어지면 빌드 결과물을 봇이 정적 파일로 서빙하는 방식을 검토한다. 지금은 하지 않는다.
