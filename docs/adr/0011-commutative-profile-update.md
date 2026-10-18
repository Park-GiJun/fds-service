# ADR-0011. 지출 프로필 갱신은 snapshot에 의존하지 않는 멱등 명령으로만 한다

- 상태: Accepted · 2026-10-18 (사용자 결정, Gemini `gemini-3.8-flash-high` 세컨드 오피니언 참고)
- 관련: ADR-0005, ADR-0010, F001 §6.1 · §8

## 맥락
ADR-0005/0010은 "같은 사용자의 이벤트는 파티션 단위로 한 consumer가 직렬 처리하므로, snapshot을 읽은 뒤 갱신하기 전에 다른 쓰기가 끼어들 수 없다"를 전제로 했다.
그래서 갱신 배치의 일부(상한 초과분 제거 개수)를 **snapshot으로 미리 계산**했다.

이 전제는 두 곳에서 깨진다.
1. **레이블 반영 경로.** detection-service는 `fds.alert-case.labeled.v1`(파티션 3)을 받아 `pending`의 거래를 `amounts`로 옮긴다. 이 토픽은 `payment.transaction.authorized.v1`(파티션 12)과 다른 리스너 스레드에서 처리된다. 서로 다른 토픽의 같은 번호 파티션이 같은 consumer 스레드에 배정된다는 보장도 없다. 따라서 같은 사용자의 프로필을 두 경로가 **동시에** 바꿀 수 있다.
2. **리밸런스 직후의 좀비 consumer.** 파티션을 빼앗긴 consumer가 같은 사용자를 한 번 더 처리하는 짧은 구간이 있다 (ADR-0010 리스크).

## 결정
1. **프로필 갱신 배치에는 snapshot에 의존하지 않는 명령만 넣는다.** 어떤 순서로 섞여 실행되어도, 몇 번 반복되어도 결과가 같아야 한다.
   - 허용: `removeRangeByScore`(윈도우·보존 기간), `add`(ZADD, member = `txnId:amount`라 같은 거래는 같은 member), `put`/`remove`(HSET/HDEL, 필드 단위), `removeRangeByRank(0, -(MAX_SAMPLES + 1))`
   - 금지: snapshot으로 계산한 개수·인덱스를 인자로 쓰는 명령, 읽은 값을 가공해 통째로 덮어쓰는 명령(`RBucket.set` 등)
   - 상한 트림은 `removeRangeByRank(0, -501)`로 한다. 원소가 500개 이하면 아무것도 지우지 않고, 넘으면 score(approvedAt)가 가장 오래된 초과분만 지운다. 앱이 개수를 계산하지 않는다.
2. **락으로 직렬화하지 않는다.** 사용자 단위 `RLock`은 쓰지 않는다 (아래 기각 사유).
3. **레이블 반영은 detection-service 안의 별도 리스너가 하되, 위 1의 명령만 쓴다.** 이것은 CLAUDE.md 불변식 1("프로필을 갱신하는 consumer를 다른 곳에 만들지 않는다")의 예외가 아니다. 프로필 소유자는 여전히 detection-service 하나다.
4. **pending의 정본은 Redis가 아니라 `evaluation` 표다.** 레이블 경로는 금액·`approvedAt`·`baseline_state`를 evaluation에서 읽는다. Redis `pending` HASH는 운영 가시성용 사본이고, TTL(키 단위 30일, 쓸 때마다 연장)은 **정리용**일 뿐이다. 만료돼도 정합성은 깨지지 않는다.
5. 배치는 원자적이지만 **롤백되지는 않는다**는 전제로 짠다. `MULTI/EXEC`는 명령 하나가 런타임 오류를 내도 나머지를 되돌리지 않고, 타임아웃이 나면 EXEC가 실행됐는지 알 수 없다. 그래서 모든 명령이 멱등이어야 하고, 실패하면 배치 전체를 그대로 다시 보낸다.

## 처리 순서

### 거래 평가 경로 (`payment.transaction.authorized.v1`) — F001 §8 그대로, 배치 내용만 바뀐다
배치(`IN_MEMORY_ATOMIC`) 1회:
① `amounts.removeRangeByScore(-inf, approvedAt − W)` ② 정상이면 `amounts.add(approvedAt, "txnId:amount")`, 이상이면 `pending.put(txnId, "amount:approvedAt")` ③ `amounts.removeRangeByRank(0, -(MAX_SAMPLES + 1))` ④ `processed.add(now, txnId)` ⑤ `processed.removeRangeByScore(-inf, now − 7d)`

### 레이블 반영 경로 (`fds.alert-case.labeled.v1`) — `txnIds`의 거래마다
| 단계 | 조건 | 동작 |
|---|---|---|
| 1 | `evaluation`에 그 `txn_id` 행이 없다 | 거래 평가가 아직 ③까지 오지 않았다 → **재시도 가능 예외**(백오프, DLT 아님) |
| 2 | `baseline_state ≠ PENDING` | 이미 반영됨(중복 레이블, outbox 재발행) → skip |
| 3 | `PENDING`인데 `processed`에 `txnId`가 없다 | 거래 평가가 ⑤(pending.put) 전이다. 지금 반영하면 뒤이어 온 pending.put이 거래를 pending에 다시 넣는다 → **재시도 가능 예외** |
| 4 | `PENDING` + `processed`에 있음 | Redis 배치 1회: `pending.remove(txnId)` + (LEGIT이면) `amounts.add(approvedAt, "txnId:amount")` + `amounts.removeRangeByRank(0, -(MAX_SAMPLES + 1))`. 금액·`approvedAt`은 evaluation 행에서 읽는다 |
| 5 | 4 성공 후 | `baseline_state`를 LEGIT이면 `INCLUDED`, FRAUD면 `EXCLUDED`로 갱신 (`WHERE baseline_state = 'PENDING'`, `modified_at` 함께) |
| 6 | 모든 txnId 완료 | offset ack |

- **Redis 배치(4)를 DB 갱신(5)보다 먼저 한다.** 반대로 하면 5 직후에 죽었을 때 재처리가 2에서 skip해 Redis에 영영 반영되지 않는다. 이 순서면 4 뒤에 죽어도 재처리가 4를 다시 실행하고(멱등), 5로 끝난다.
- 레이블 경로는 윈도우 제거를 하지 않는다. 윈도우 밖의 오래된 LEGIT 거래가 들어가도 다음 거래 평가 배치 ①이 지운다.
- 1·3의 재시도가 길어지면(거래 평가 경로가 Redis/DB 장애로 pause된 경우) 레이블 리스너도 같은 규칙으로 pause한다. DLT로 보내지 않는다.

## 남는 효과 (수용)
- 거래 평가가 snapshot을 읽은 뒤 배치를 실행하기 전에 레이블이 반영되면, 그 평가는 **방금 LEGIT으로 복구된 거래가 빠진 baseline**으로 판정한다. 레이블이 몇 ms 늦게 도착한 것과 같은 결과라서 수용한다.
- 좀비 consumer가 같은 거래를 두 번 처리해도 배치 명령이 멱등이라 프로필은 같다. 알림 중복은 기존대로 `alertId` UNIQUE가 흡수한다.
- 지연 도착 거래(오래된 `approvedAt`)는 rank 트림에서 가장 먼저 잘릴 수 있다. 고정 용량 윈도우의 의도된 동작이다.

## 기각한 대안
- **사용자 단위 `RLock`**: lease가 만료된 뒤 늦게 도착한 쓰기를 막을 fencing 수단이 없어 좀비 문제를 실제로는 막지 못한다. 거래마다 2 RTT가 늘고, 락 고착 시 수동 해제가 필요하다. (Gemini는 "RLock은 스레드 ID 기반이라 코루틴에서 unlock이 실패한다"고도 했지만, Redisson async API는 threadId를 직접 넘길 수 있어 결정적 사유는 아니다.)
- **레이블을 별도 키에 적고 다음 거래 때 합치기**: 그 사용자가 다시 결제하지 않으면 레이블이 영영 반영되지 않는다.
- **레이블을 거래 평가와 같은 순서 경로로 합치기**(내부 토픽 재발행, 같은 컨테이너에서 두 토픽 소비): 토픽 간 파티션 배정이 같은 스레드로 간다는 보장이 없고, 토픽·DLT·홉이 늘어난다.

## 결과
- `MAX_SAMPLES` 트림이 Redis 안에서 끝나므로 ADR-0010의 "상한 초과 개수는 snapshot으로 미리 계산" 규칙은 폐기한다.
- evaluation에 `txn_id` 단독 조회 인덱스가 필요하다 (`idx_evaluation_txn_id`, F001 §6.2).
- M5의 pending 자동 승격도 evaluation(`baseline_state = PENDING`)을 기준으로 설계한다.
- 스파이크 S7에서 확인할 것: `removeRangeByRank(0, -501)` 동작, 배치 중 명령 오류 시 나머지가 반영되는지, 타임아웃 후 재전송 시 결과가 같은지.
