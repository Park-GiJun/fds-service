# ADR-0005. 지출 프로필은 detection-service가 소유

- 상태: Accepted · 2026-10-16

## 맥락
profile-service를 따로 두고 같은 토픽을 별도 consumer group으로 소비하면, 평가 대상 거래가 평가 전에 프로필에 반영될 수 있다. 그러면 100만 원 거래가 max를 100만 원으로 만든 뒤 자기 자신과 비교되어 탐지에 실패한다. (F001 §4.1)

## 결정
- 프로필 읽기 → 평가 → 갱신을 detection-service 한 곳에서 **userId 파티션 단위로 직렬 처리**한다.
- 갱신은 알림 발행이 확정된 **뒤에** 원자적으로 한다 (Redisson `RBatch` 원자 모드, ADR-0010. 초안의 Lua 방식은 폐기).
- 갱신 배치는 snapshot에 의존하지 않는 멱등 명령만 쓴다. 레이블 반영 경로가 다른 스레드에서 동시에 쓸 수 있기 때문이다 (ADR-0011).
- 이상 판정 거래는 baseline에서 제외(PENDING)하고, 운영자 피드백으로만 포함시킨다.

## 대안
- 별도 profile-service + 이벤트 시간 watermark로 "평가 시점 이전까지만" 조회: 구현 복잡도가 높고, 결국 순서 보장 문제를 다시 풀어야 한다.

## 결과
- 파티션 수(초기 12)가 detection-service 병렬도의 상한이 된다.
- 프로필이 필요한 다른 서비스는 이벤트 snapshot이나 detection-service API를 쓴다.
