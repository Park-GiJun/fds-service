# ADR-0007. 이벤트 직렬화 포맷

- 상태: **Accepted** · 2026-10-16

## 맥락
홈서버 Kafka에 Schema Registry가 없다. lab-server는 key와 value 모두 `StringSerializer` + JSON(Jackson 3)으로 운영 중이다.

## 결정
- key와 value는 `String`, value는 **JSON + envelope**(`eventId`, `eventType`, `schemaVersion`, `occurredAt`, `producer`, `payload`).
- 직렬화 설정은 공통 yml(`config-repo/application.yml`) 한 곳에만 둔다. 서비스마다 다르게 설정하면 계약이 깨진다.
- 계약은 `libs/contracts`의 Kotlin data class와 스냅샷 테스트로 지킨다.
- 하위 호환: 필드 추가만 허용한다(소비자는 unknown 필드를 무시). 삭제나 의미 변경은 `v{N+1}` 토픽으로 한다.
- Jackson은 **3**(`tools.jackson.*`)이다.

## 결과
- 사람이 읽기 쉽다. 대신 스키마 강제는 테스트에 의존한다.
