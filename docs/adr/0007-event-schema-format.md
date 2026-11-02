# ADR-0007. 이벤트 직렬화 포맷

- 상태: **Accepted** · 2026-10-16

## 맥락
홈서버 Kafka에 Schema Registry가 없다. lab-server는 key와 value 모두 `StringSerializer` + JSON(Jackson 3)으로 운영 중이다.

## 결정
- key와 value는 `String`, value는 **JSON + envelope**(`eventId`, `eventType`, `schemaVersion`, `occurredAt`, `producer`, `payload`).
- 직렬화 설정은 공통 yml(`libs/shared`의 `fds-common.yml`, ADR-0017) 한 곳에만 둔다. 서비스마다 다르게 설정하면 계약이 깨진다.
- 계약은 `libs/contracts`의 Kotlin data class와 스냅샷 테스트로 지킨다.
- (2026-10-18 추가) JSON 매퍼 설정(`Instant` 표현, 모르는 필드 무시, enum 이름)도 contracts의 **`ContractJson`** 한 곳에 둔다. Spring 서비스와 시뮬레이션 앱(Ktor)이 같은 매퍼로 직렬화한다. 직렬화 규칙도 두 시스템 사이의 약속이기 때문이다. 그래서 contracts는 Jackson에는 의존한다 (Spring·Kafka·R2DBC는 여전히 금지).
- 하위 호환: 필드 추가만 허용한다(소비자는 unknown 필드를 무시). 삭제나 의미 변경은 `v{N+1}` 토픽으로 한다.
- Jackson은 **3**(`tools.jackson.*`)이다.

## 결과
- 사람이 읽기 쉽다. 대신 스키마 강제는 테스트에 의존한다.
