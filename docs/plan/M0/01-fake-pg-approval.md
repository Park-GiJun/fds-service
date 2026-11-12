# M0-01. fake-pg 승인 API

> 근거: [SIM001 §2.4 · §6 · §8.1](../../design/SIM001-traffic-simulation.md). 표는 `infra/db/fake-pg/V1__payment_ledger.sql`을 그대로 쓴다 (홈서버 적용됨).
> 끝나면: M0 DoD의 fake-pg 항목과 종단 확인 2단계(traffic-bot → fake-pg 승인 1건)가 닫힌다.

## 단계

- [x] 1. 의존성 · 설정: spring-kafka · `r2dbc-postgresql` · shared testFixtures, producer · `fds.db.*`, 배포 compose DB env · `infra-net` (Claude)
- [x] 2. `libs/kernel` 422 카테고리 `UnprocessableException` + `GlobalExceptionHandler.statusOf` (사용자)
- [ ] 3. Jenkins Secret file `fds-service-env`에 `FAKEPG_DB` · `DB_USERNAME` · `DB_PASSWORD` 추가. **다음 배포 전에 필수다** (없으면 compose 전체가 실패한다) (사용자)
- [x] 4. domain `payment`: 원장 기록 · `PaymentLedgerEntryType` · `PaymentLedgerState` · `PaymentLedgerDecision`, 같은 키 · 다른 본문 판정, 미래 시각 판정, `approvedAt` 마이크로초 절단, `txnId` ULID(`Clock` · `Random` 주입), `amount > 0`. 테스트 골격은 있다(`fake-pg/src/test` `PaymentFixtures`). 테스트가 통과하게 구현한다 (사용자)
- [x] 5. `FakePgErrorCode` + 예외 3개(400 · 422 · 503, SIM001 §8.1) (사용자)
- [x] 6. 원장 이름 바꾸기를 코드에 맞춘다(naming §1 결제 원장 · §2.2 서비스 예외): `LedgerEntryModel` · `EntryType` · `LedgerState` · `LedgerDecision` 을 지우고 포트 · Table · 테스트 · fixture 참조를 바꾼다. `ApprovalTime`은 그대로 둔다(`ApprovedAtPolicy` 기각: 용어집에서 `Policy`는 금지 별칭이다). `PaymentExceptions.kt`는 `FakePgExceptions.kt` 하나로 합친다. 그다음 persistence: `PaymentLedgerTable`(`toModel` · `assign`) + 조회 · 추가 어댑터. 추가는 `insertIgnore`이고 `insertedCount == 0`이면 `LedgerAppendResult.Conflict`다 (포트 모양 SIM001 §8.1). `PaymentLedgerTableTest`(`TestDatabase.migrated("fake-pg")`): 왕복, 세 UNIQUE(`key_entry` · `key_decision` · `txn_entry`)가 모두 `Conflict`가 되는지, `Conflict` 뒤 `write { }`가 커밋되고 다음 트랜잭션이 동작하는지, CHECK 위반(`amount = 0`)은 예외인지 (사용자)
- [ ] 7. message (포트 모양 SIM001 §8.1): `libs/shared` `UuidV7Generator` + `UuidV7GeneratorTest`(SIM001 §8.1 표), fake-pg `ClockConfig` 옆에 빈 등록(`Random.Default`). contracts 스냅샷을 testFixtures로 옮기고 `ContractSnapshots.read(topic)` 추가(`ContractSnapshotTest`도 이걸 쓴다). `PaymentCommandMessagePort.publishTransactionAuthorized(TransactionAuthorizedV1)` + `PaymentCommandMessageAdapter`(SIM001 §8.1 어댑터 표). `KafkaTopicConfig`에 `RequiredTopics`(`FdsTopics.PARTITIONS`에서 꺼낸다). `EchoWebAdapterTracingTest`에 `FdsKafkaAutoConfiguration` exclude 추가. `PaymentCommandMessageAdapterTest`(`MockProducer`, 테스트 4개: `eventId` 뺀 스냅샷 비교 · `eventId` v7 · 레코드 · 실패 503) (사용자)
- [ ] 8. application: `PaymentCommandHandler`(SIM001 §8.1 "승인 핸들러" 표). 키 단위 `Mutex` 256칸 안에서 §6.1 1~5단계, `MAX_ATTEMPTS = 4` → 503, `KeyMismatch` → 422, `PUBLISHED` 추가 `Conflict`는 성공. `TxnIdGenerator` 빈은 `UuidV7Generator`와 같은 config에서 `Random.Default`. `PaymentCommandHandlerTest`(진짜 DB + 발행 대역, 테스트 8개, 병렬 8건 → 발행 1건 포함) (사용자)
- [ ] 9. web: `POST /v1/payments` WebAdapter + `PaymentDtos`. `Idempotency-Key`는 길이 36을 먼저 보고 `UUID.fromString`. 검사 순서는 §6.1 (사용자)
- [ ] 10. 홈서버 DB · 브로커로 curl 확인 (아래 확인 기준) (사용자 실행, Claude 기록)
- [ ] 11. traffic-bot 승인 클라이언트: `@HttpExchange` `POST /v1/payments`, response timeout은 fake-pg `delivery.timeout.ms`(10s)보다 길게(예: 15s), `/carry`용과 따로 (사용자)
- [ ] 12. 종단 확인 2단계: 봇 → fake-pg 승인 1건 (`Idempotency-Key`, 발행 ack 후 200, 토픽에 레코드 1건). **봇에서 이 1건을 어떻게 트리거할지(임시 Discord 명령 · 제어 API)는 11 전에 정한다** (사용자 결정)

## 확인 기준

이전 구현(Rust, 실제 DB · 브로커)에서 통과한 것을 새 구현의 비교 기준으로 쓴다.

- 같은 키 재요청이면 같은 `txnId` · `approvedAt`으로 200, 재발행 없음
- 같은 키 · 다른 금액 → 422 `IDEMPOTENCY_KEY_MISMATCH`
- 키 없음 · 36자 UUID 아님 → 400. 미래 `simulatedApprovedAt` → 400이고 원장 기록 없음
- 과거 `simulatedApprovedAt`은 마이크로초로 절단된다
- 브로커가 죽으면 503 `PG_UNAVAILABLE`, 복구 후 같은 키로 재시도하면 같은 `txnId`로 발행
- 같은 키 병렬 요청(8건) → 전부 같은 `txnId`, 원장 2행(`AUTHORIZED` · `PUBLISHED`), 레코드 1건
- envelope 필드가 contracts 스냅샷과 같고 `occurredAt = approvedAt`, 레코드 timestamp는 발행 시각(CreateTime), key = `userId`
- 이전 구현에서 확인하지 못한 것: UNIQUE 재조회 분기를 실제로 타는지, 3회 초과 503 → 핸들러 테스트로 확인한다
- 테스트 사용자는 시뮬레이션 사용자와 겹치지 않는 이름(`u_smoke_…`)을 쓴다
