# ADR-0009. Kafka 클라이언트: spring-kafka (lab-server와 동일)

- 상태: Accepted · 2026-10-16

## 맥락
서비스는 WebFlux + coroutine이라 Reactor Kafka도 후보였다. 하지만 Reactor Kafka는 2025-05-20에 공식 개발 중단이 발표됐다(1.3이 마지막 minor, Reactor BOM에서도 제외). 홈서버의 lab-server는 `spring-kafka`로 운영 중이다.

## 결정
- **`spring-kafka`를 쓴다. Reactor Kafka는 쓰지 않는다.** `ReactiveKafka*Template`도 쓰지 않는다 (deprecated).
- 직렬화·acks·idempotence 같은 공통 설정은 공통 yml 한 곳에 둔다 (ADR-0007).
- 리스너를 `suspend` 함수로 쓸 수 있는지는 공통 기반을 만들 때(M0) 확인한다. 안 되면 리스너 안에 `runBlocking` 경계를 두고, 그 경계를 application 계층으로 내려보내지 않는다 (lab-server 규칙과 같다).

## F001과 맞추기 위해 지킬 것
1. **파티션 순서**: 리스너 `concurrency`를 파티션 수 이하로 둔다. 컨테이너 스레드 하나가 맡은 파티션을 순서대로 처리하므로 같은 userId는 직렬로 처리된다 (ADR-0005). 리스너 안에서 레코드 처리를 별도 코루틴으로 **fire-and-forget 하지 않는다.** 그러면 순서와 ack 보장이 모두 깨진다.
2. **수동 ack**: `AckMode.MANUAL`(또는 `MANUAL_IMMEDIATE`)을 쓰고, `Acknowledgment.acknowledge()`는 F001 §8의 ⑤단계가 끝난 뒤에만 부른다. `suspend` 리스너를 쓰면 `asyncAcks` 동작도 함께 확인한다.
3. **에러 처리**: 레코드 단위 오류는 `DefaultErrorHandler`(지수 백오프)로 재시도하고, 그래도 실패하면 `DeadLetterPublishingRecoverer`로 `{topic}.DLT`에 보낸다.
4. **인프라 장애**: Redis/DB 장애는 DLT로 보내지 않는다. 재시도를 계속하거나 `KafkaListenerEndpointRegistry`로 컨테이너를 pause한다. 레코드를 건너뛰지 않는다.
5. **Producer**: `KafkaTemplate.send()`의 결과(ack)를 기다린 뒤에 다음 단계로 간다 (F001 §8 ④).

## 결과
- lab-server와 운영 방식·설정·장애 대응 노하우를 공유할 수 있다.
- Kafka 타입은 `adapter/inbound/message`, `adapter/outbound/message` 안에만 둔다. application 계층은 `suspend` port만 본다.
