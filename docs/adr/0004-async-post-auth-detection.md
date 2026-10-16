# ADR-0004. Phase 1은 승인 후 비동기 탐지

- 상태: Accepted · 2026-10-16

## 맥락
첫 목표는 "이상 금액 **알림**"이다. 결제를 차단하는 것이 아니다.

## 결정
- fake-pg는 승인 후 이벤트만 발행하고, FDS는 Kafka로 비동기 평가한다.
- 장애 시 **fail-open(평가 생략)하지 않는다.** Redis/DB 장애면 파티션을 pause하고 lag가 쌓이게 둔다. 지연은 허용하지만 누락은 허용하지 않는다.

## 대안
- 동기 pre-auth 스코어링: latency budget(예: 100ms), timeout 시 fail-open, 캐시 warm-up 같은 설계가 추가로 필요하다. Phase 2로 미룬다.

## 결과
- 결제 경로가 FDS 장애의 영향을 받지 않는다.
- Phase 2로 가도 도메인의 `evaluate()`를 그대로 재사용할 수 있게 순수 함수로 유지한다.
