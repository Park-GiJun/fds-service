# ADR-0009. Kafka 클라이언트: Reactor Kafka

- 상태: Accepted · 2026-10-16 (사용자 결정)

## 맥락
서비스 전체가 WebFlux + coroutine이다. Kafka 소비와 발행도 같은 non-blocking 모델(backpressure 포함)로 맞추고 싶다.

## 결정
- 소비와 발행 모두 **Reactor Kafka**(`KafkaReceiver` / `KafkaSender`)를 쓴다.
- Reactor Kafka 타입은 **`adapter/in/message`, `adapter/out/message` 안에만** 둔다. application 계층은 `suspend` port만 본다.

## ⚠ 알려진 리스크 (리뷰 의견)
- **2025-05-20 공식 개발 중단 발표.** 1.3이 마지막 minor이고, 이후에는 필수 수정만 한다. Reactor BOM에서도 빠진다.
  Spring Kafka의 `ReactiveKafkaProducerTemplate`/`ReactiveKafkaConsumerTemplate`도 deprecated, 제거 예정이다.
  → Boot BOM이 버전을 관리하지 않을 수 있으니 `libs.versions.toml`에서 **직접 고정**한다.
- **kafka-clients 버전 호환.** Boot 4.x가 가져오는 kafka-clients(4.x 라인)와 Reactor Kafka 1.3.x가 함께 동작하는지 **M0에서 확인한다.** 충돌하면 kafka-clients를 고정할지, 아래 탈출 경로를 탈지 이 ADR을 개정해 결정한다.
- 홈서버의 다른 프로젝트(lab-server)는 `spring-kafka`를 쓴다. 운영 노하우를 공유할 수 없다.

## 반드시 지킬 구현 규칙 (F001 정합성)
1. **파티션 순서 보존.** ADR-0005는 같은 userId를 직렬로 처리해야 성립한다.
   `receive().groupBy { it.partition() }.flatMap({ g -> g.concatMap(::process) }, partitionCount)` 형태로 쓴다.
   **그냥 `flatMap`을 쓰면 순서가 깨져** baseline 오염 문제(F001 §4.1)가 다시 생긴다.
2. **오프셋은 처리 완료 뒤에만.** `ReceiverOffset.acknowledge()`는 F001 §8의 ⑤단계가 끝난 다음에 부른다. auto-commit 금지.
3. **인프라 장애 시 pause.** Redis/DB 장애면 `doOnConsumer { it.pause(assignment) }`로 파티션을 멈춘다. 에러를 삼키고 다음 레코드로 넘어가지 않는다.
4. **에러로 receive Flux가 종료되지 않게** 한다. 레코드 단위 에러는 재시도 후 DLT로 보내고, 스트림 자체는 재구독(retryWhen)으로 복구한다.
5. **Producer**: `enable.idempotence=true`, `acks=all`. `KafkaSender.send()`의 결과(ack)를 기다린 뒤에 다음 단계로 간다(F001 §8 ④).

## 탈출 경로
port 경계에 가둬 두었으므로, 교체할 때는 adapter만 `spring-kafka` `@KafkaListener` + `suspend`로 바꾸면 된다. 도메인과 application 변경은 없어야 한다. 그렇게 되는지는 리뷰 때 확인한다.
