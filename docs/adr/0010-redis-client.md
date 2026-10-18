# ADR-0010. Redis 접근: Redisson (+ Caffeine 로컬 캐시), Lua 스크립트 미사용

- 상태: Accepted · 2026-10-16 (사용자 결정)

## 맥락
F001 초안은 지출 프로필 갱신(윈도우 밖 제거 → 상한 초과분 제거 → 표본 추가 → processed 마킹)을 **Lua 스크립트 한 번**으로 원자 처리하도록 했다.
사용자 결정에 따라 **직접 작성하는 Lua 스크립트는 쓰지 않는다.** Redis 접근은 라이브러리 API로만 한다. lab-server도 Redisson(`redisson-spring-boot-starter`)을 쓴다.

## 결정
1. **Redis 클라이언트는 Redisson**이다. `redisson-spring-boot-starter`를 쓴다 (Boot 4.1이므로 starter 기본값인 `redisson-spring-data-41`을 그대로 쓴다. lab은 4.0이라 `-40`으로 바꿔 끼운다).
2. **Lua 스크립트(`EVAL`, `RScript`)를 직접 쓰지 않는다.** Redisson 객체(`RScoredSortedSet`, `RMap`, `RBucket`, `RBatch`, `RLock`)의 API만 쓴다.
3. **여러 키를 함께 바꾸는 갱신은 `RBatch` + `BatchOptions.executionMode(IN_MEMORY_ATOMIC)`** 로 한다. 명령들이 `MULTI/EXEC`로 묶여 중간에 다른 명령이 끼어들지 않는다. 단 **롤백은 없다** — 명령 하나가 런타임 오류를 내도 나머지는 반영되고, 타임아웃이면 실행 여부를 알 수 없다. 그래서 배치 안 명령은 전부 멱등이어야 한다 (ADR-0011).
4. **코루틴 연결**: Redisson의 async API(`RFuture`)를 `toCompletableFuture().await()`로 받는다. 블로킹 API(`RedissonClient`의 동기 메서드)는 이벤트 루프에서 쓰지 않는다.
5. **Caffeine은 로컬(프로세스 내) 캐시 전용**이다. 다음 조건을 **모두** 만족할 때만 쓴다.
   - 읽기가 대부분이고 바뀌는 일이 드물다 (예: 룰셋 스냅샷, 정적 참조 데이터)
   - 인스턴스마다 값이 잠깐 달라도 정합성이 깨지지 않는다
   - TTL 또는 명시적 무효화 경로가 있다
   → **지출 프로필, 멱등 처리 이력, cooldown처럼 정합성이 필요한 상태에는 Caffeine을 쓰지 않는다.** 이런 상태는 Redis(Redisson) 또는 DB에 둔다 (alert-service의 cooldown은 DB로 판정한다, F001 §6.3). Redisson의 near cache(`RLocalCachedMap`)도 같은 이유로 프로필에는 쓰지 않는다.

## F001 갱신 방식 (Lua → RBatch)
| 단계 | 초안 (Lua) | 변경 (Redisson) |
|---|---|---|
| 읽기 (snapshot) | `ZRANGE` 등 | `RScoredSortedSet.readAllAsync()` 등. 쓰기와 같은 트랜잭션일 필요는 없다 (아래 근거) |
| 갱신 | Lua 1회 | `RBatch(IN_MEMORY_ATOMIC)` 1회: ① `removeRangeByScore`(윈도우 밖) ② `amounts.add` 또는 `pending.put` ③ 상한 트림 `removeRangeByRank(0, -501)` ④ `processed.add` ⑤ `processed.removeRangeByScore`(보존 7일 지난 항목) |

**읽기와 갱신을 한 트랜잭션으로 묶지 않아도 되는 이유** (ADR-0011로 개정): 처음에는 "같은 사용자는 한 consumer가 직렬 처리하므로 끼어드는 쓰기가 없다"를 근거로 삼았다. 하지만 레이블 반영 경로와 좀비 consumer 때문에 이 전제는 성립하지 않는다. 대신 **배치에 snapshot에 의존하지 않는 멱등 명령만 넣어서**, 끼어드는 쓰기가 있어도 결과가 같게 만든다.

## 리스크
- **리밸런스 직후의 좀비 consumer.** 파티션을 빼앗긴 consumer가 같은 사용자를 한 번 더 처리할 수 있다. 배치 명령이 멱등이라 프로필은 같게 남는다 (ADR-0011). 사용자 단위 `RLock`은 lease 만료 후의 늦은 쓰기를 막지 못해서 쓰지 않는다.
- `IN_MEMORY_ATOMIC`은 배치 안 명령을 메모리에 모았다가 `MULTI/EXEC`로 보낸다. 배치 **안에서** 앞 명령의 결과를 다음 명령의 입력으로 쓸 수 없다. 상한 초과분은 `removeRangeByRank(0, -501)`처럼 개수 계산 없이 지운다. snapshot으로 계산한 값을 배치 인자로 넣지 않는다 (ADR-0011).
- Redisson의 Spring Boot 4.1 호환과 `IN_MEMORY_ATOMIC`의 실제 동작은 **M0 스파이크 S7**에서 확인한다.

## 대안
- Lua 스크립트: 한 번의 왕복으로 읽기와 쓰기까지 원자 처리할 수 있지만, 사용자 결정으로 쓰지 않는다.
- Spring Data Redis(Lettuce) `ReactiveRedisTemplate` + `MULTI`: 리액티브 트랜잭션 지원이 불편하고, lab과도 다르다.
