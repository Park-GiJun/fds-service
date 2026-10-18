# ADR-0009. Kafka 클라이언트: spring-kafka (lab-server와 동일)

- 상태: Accepted · 2026-10-16

## 맥락
서비스는 WebFlux + coroutine이라 Reactor Kafka도 후보였다. 하지만 Reactor Kafka는 2025-05-20에 공식 개발 중단이 발표됐다(1.3이 마지막 minor, Reactor BOM에서도 제외). 홈서버의 lab-server는 `spring-kafka`로 운영 중이다.

## 결정
- **`spring-kafka`를 쓴다. Reactor Kafka는 쓰지 않는다.** `ReactiveKafka*Template`도 쓰지 않는다 (deprecated).
- 직렬화·acks·idempotence 같은 공통 설정은 공통 yml 한 곳에 둔다 (ADR-0007).
- **`@KafkaListener`는 `suspend` 함수로 쓰지 않는다.** 리스너는 일반 함수이고, 메서드 안에 `runBlocking(MDCContext()) { … }` 경계를 두어 UseCase(`suspend`)를 부른 뒤 `ack.acknowledge()` 한다. 이 경계를 application 계층으로 내려보내지 않는다 (lab-server 규칙과 같다). — 2026-10-18 M0 스파이크 S3 결과로 확정 (아래)

## F001과 맞추기 위해 지킬 것
1. **파티션 순서**: 리스너 `concurrency`를 파티션 수 이하로 둔다. 컨테이너 스레드 하나가 맡은 파티션을 순서대로 처리하므로 같은 userId는 직렬로 처리된다 (ADR-0005). 리스너 안에서 레코드 처리를 별도 코루틴으로 **fire-and-forget 하지 않는다.** 그러면 순서와 ack 보장이 모두 깨진다.
2. **수동 ack**: `AckMode.MANUAL`을 쓰고(`libs/shared`가 코드로 강제), `Acknowledgment.acknowledge()`는 F001 §8의 ⑤단계가 끝난 뒤에만 부른다. MANUAL 은 poll 묶음 단위로 커밋하므로 크래시하면 **마지막 커밋 이후 처리분이 다시 온다** — 소비자 멱등(processed, alertId UNIQUE)이 흡수한다.
3. **에러 처리**: 레코드 단위 오류는 `DefaultErrorHandler`(지수 백오프)로 재시도하고, 그래도 실패하면 `DeadLetterPublishingRecoverer`로 `{topic}.DLT`에 보낸다.
4. **인프라 장애**: Redis/DB 장애는 DLT로 보내지 않는다. 재시도를 계속하거나 `KafkaListenerEndpointRegistry`로 컨테이너를 pause한다. 레코드를 건너뛰지 않는다.
5. **Producer**: `KafkaTemplate.send()`의 결과(ack)를 기다린 뒤에 다음 단계로 간다 (F001 §8 ④).

## 결과
- lab-server와 운영 방식·설정·장애 대응 노하우를 공유할 수 있다.
- Kafka 타입은 `adapter/inbound/message`, `adapter/outbound/message` 안에만 둔다. application 계층은 `suspend` port만 본다.

## M0 스파이크 S3 결과 (2026-10-18, 로컬 compose · Kafka 4.0.2 · spring-kafka 4.1.1)
파티션 2 × 키 100 × 키당 50건(5000건), concurrency 2, 레코드마다 0~3ms 처리 지연 + DB insert.

| 리스너 | 키별 순서 위반 | 같은 파티션 안 동시 처리 | 컨테이너 설정 |
|---|---|---|---|
| `suspend fun` | **2122 / 5000** | 4989 | ackMode=MANUAL, asyncAcks=false |
| 일반 함수 + `runBlocking` 경계 | **0 / 5000** | 0 (시계 차이로 보이는 9건 제외) | ackMode=MANUAL, asyncAcks=false |

- `suspend` 리스너는 컨테이너가 코루틴 완료를 기다리지 않고 다음 레코드를 넘긴다. 같은 파티션(= 같은 userId)이 동시에 처리되어 ADR-0005 의 직렬 처리가 깨진다. asyncAcks 도 꺼진 채라 ack 가 처리 순서와 어긋나 커밋될 위험까지 있다 → **금지**.
- 크래시(강제 kill) 후 재기동:

| AckMode | 유실 | 중복 | 처리량(같은 조건) |
|---|---|---|---|
| `MANUAL` (채택) | 0 | 961 (kill 시점 처리 1961건 중 커밋은 1000건 — poll 묶음 단위 커밋) | 약 266건/s |
| `MANUAL_IMMEDIATE` | 0 | 0 (ack 마다 동기 커밋) | 약 98건/s |

- `MANUAL`을 유지한다. at-least-once 와 소비자 멱등이 원래 설계이고(F001 §8), 커밋마다 브로커 왕복이 생기는 `MANUAL_IMMEDIATE`는 처리량이 1/2.7 로 떨어진다. 크래시 중복의 상한을 줄여야 하면 `max.poll.records`를 낮추는 쪽으로 조정한다.
- 함께 확인: shared 자동 설정(`FdsKafkaAutoConfiguration`)이 실제 컨텍스트에서 MANUAL 강제·기동 시 토픽 검증을 수행한다. 처음에는 `before = KafkaAutoConfiguration`이라 `@ConditionalOnBean(KafkaAdmin/KafkaOperations)`이 성립하지 않아 에러 핸들러·토픽 검증기가 등록되지 않았다 → `after`로 고쳤다.
