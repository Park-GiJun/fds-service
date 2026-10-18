# ADR-0002. Ktor는 시뮬레이션 영역에만 사용

- 상태: Accepted · 2026-10-16

## 맥락
스택에 Spring Boot와 Ktor가 둘 다 들어 있다. 같은 역할의 서비스를 두 프레임워크로 나눠 만들면 설정, 디스커버리, 관측성이 전부 두 벌이 된다.
거래 데이터는 전부 봇이 만들고, 봇이 호출할 가짜 결제 서버도 필요하다.

## 결정
- `traffic-bot`: Ktor server(제어 API) + Ktor client + 코루틴 기반 스케줄러. 수천 명의 가상 사용자를 코루틴으로 돌린다.
- `fake-pg`: Ktor server. 승인 처리 후 Kafka에 `payment.transaction.authorized.v1`을 발행한다. 지연·실패 주입 옵션을 둔다.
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
