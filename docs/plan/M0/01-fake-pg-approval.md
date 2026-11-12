# M0-01. fake-pg 승인 API

> 근거: [SIM001 §2.4 · §6 · §8.1](../../design/SIM001-traffic-simulation.md). 표는 `infra/db/fake-pg/V1__payment_ledger.sql`을 그대로 쓴다 (홈서버 적용됨).
> 끝나면: M0 DoD의 fake-pg 항목과 종단 확인 2단계(traffic-bot → fake-pg 승인 1건)가 닫힌다.
> 순서: 7(발행) → 8(핸들러) → 9(web) → 10(curl) → 11 · 12(봇) → 13(종단 확인). 7~9의 설계는 SIM001 §8.1에 있다.

## 단계

- [x] 1. 의존성 · 설정: spring-kafka · `r2dbc-postgresql` · shared testFixtures, producer · `fds.db.*`, 배포 compose DB env · `infra-net` (Claude)
- [x] 2. `libs/kernel` 422 카테고리 `UnprocessableException` + `GlobalExceptionHandler.statusOf` (사용자)
- [ ] 3. Jenkins Secret file `fds-service-env`에 `FAKEPG_DB` · `DB_USERNAME` · `DB_PASSWORD` 추가. **다음 배포 전에 필수다** (없으면 compose 전체가 실패한다) (사용자)
- [x] 4. domain `payment`: 원장 기록 · `PaymentLedgerEntryType` · `PaymentLedgerState` · `PaymentLedgerDecision`, 같은 키 · 다른 본문 판정, 미래 시각 판정, `approvedAt` 마이크로초 절단, `txnId` ULID(`Clock` · `Random` 주입), `amount > 0`. 테스트 골격은 있다(`fake-pg/src/test` `PaymentFixtures`). 테스트가 통과하게 구현한다 (사용자)
- [x] 5. `FakePgErrorCode` + 예외 3개(400 · 422 · 503, SIM001 §8.1) (사용자)
- [x] 6. 원장 이름 바꾸기를 코드에 맞춘다(naming §1 결제 원장 · §2.2 서비스 예외): `LedgerEntryModel` · `EntryType` · `LedgerState` · `LedgerDecision` 을 지우고 포트 · Table · 테스트 · fixture 참조를 바꾼다. `ApprovalTime`은 그대로 둔다(`ApprovedAtPolicy` 기각: 용어집에서 `Policy`는 금지 별칭이다). `PaymentExceptions.kt`는 `FakePgExceptions.kt` 하나로 합친다. 그다음 persistence: `PaymentLedgerTable`(`toModel` · `assign`) + 조회 · 추가 어댑터. 추가는 `insertIgnore`이고 `insertedCount == 0`이면 `LedgerAppendResult.Conflict`다 (포트 모양 SIM001 §8.1). `PaymentLedgerTableTest`(`TestDatabase.migrated("fake-pg")`): 왕복, 세 UNIQUE(`key_entry` · `key_decision` · `txn_entry`)가 모두 `Conflict`가 되는지, `Conflict` 뒤 `write { }`가 커밋되고 다음 트랜잭션이 동작하는지, CHECK 위반(`amount = 0`)은 예외인지 (사용자)
- [ ] 7. message (포트 모양 SIM001 §8.1): `libs/shared` `UuidV7Generator` + `UuidV7GeneratorTest`(SIM001 §8.1 표), fake-pg `ClockConfig` 옆에 빈 등록(`Random.Default`). contracts 스냅샷을 testFixtures로 옮기고 `ContractSnapshots.read(topic)` 추가(`ContractSnapshotTest`도 이걸 쓴다). `PaymentCommandMessagePort.publishTransactionAuthorized(TransactionAuthorizedV1)` + `PaymentCommandMessageAdapter`(SIM001 §8.1 어댑터 표). `KafkaTopicConfig`에 `RequiredTopics`(`FdsTopics.PARTITIONS`에서 꺼낸다). `EchoWebAdapterTracingTest`에 `FdsKafkaAutoConfiguration` exclude 추가. `PaymentCommandMessageAdapterTest`(`MockProducer`, 테스트 4개: `eventId` 뺀 스냅샷 비교 · `eventId` v7 · 레코드 · 실패 503) (사용자)
- [ ] 8. application: `PaymentCommandHandler`(SIM001 §8.1 "승인 핸들러" 표). 키 단위 `Mutex` 256칸 안에서 §6.1 1~5단계, `MAX_ATTEMPTS = 4` → 503, `KeyMismatch` → 422, `PUBLISHED` 추가 `Conflict`는 성공. `TxnIdGenerator` 빈은 `UuidV7Generator`와 같은 config에서 `Random.Default`. `PaymentCommandHandlerTest`(진짜 DB + 발행 대역, 테스트 8개, 병렬 8건 → 발행 1건 포함) (사용자)
- [ ] 9. web: `PaymentWebAdapter` + `PaymentDtos.kt`(SIM001 §8.1 "결제 WebAdapter" 표). 헤더는 `String?`로 받아 `IdempotencyKeyHeader.parse`, 본문 형식 오류는 컨트롤러 안 `@ExceptionHandler(ServerWebInputException)` → 400 `INVALID_PAYMENT_REQUEST`. `PaymentWebAdapterTest`(테스트 5묶음) (사용자)
- [ ] 10. 홈서버 DB · 브로커로 curl 확인 (아래 확인 기준). 3단계(Jenkins Secret)가 먼저다 (사용자 실행, Claude 기록)
- [ ] 11. traffic-bot 승인 클라이언트(SIM001 §8.2 "fake-pg 승인 클라이언트" 표): `PaymentCommandClientPort` + sealed `PaymentClientResult`, `FakePgPaymentHttpClient`, 승인용 `WebClient`(`sim.fake-pg.payment-response-timeout-millis` 15000), `PaymentCommandClientAdapter`. 어댑터 테스트: 200 · 400 · 422 · 503 · timeout이 각 결과 타입이 되는지 (사용자)
- [ ] 12. 연결 확인 결제(SIM001 §5.5 `/pay` · §5.1 `POST /api/sim/payments`): `RequestSmokePaymentUseCase` + 핸들러(`sim.smoke-payment.*`, 고정 사용자 `u_smoke_000001`, 정답 발행 없음, 재시도 없음), `PayDiscordAdapter`(observation `command=pay`, `updateCommands()`에 `/pay` 추가), web 경로. 핸들러 · 어댑터 테스트 (사용자)
- [ ] 13. 종단 확인 2단계: Discord `/pay` 와 curl `POST /api/sim/payments` 로 승인 1건씩. 발행 ack 후 200, 토픽에 레코드 1건, 같은 `key`로 다시 보내면 같은 `txnId`이고 레코드가 늘지 않는다. Tempo에서 봇 → fake-pg → producer span이 한 trace인지 본다 (사용자 실행, Claude 기록)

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
- 테스트 사용자는 시뮬레이션 사용자와 겹치지 않는 이름(`u_smoke_…`)을 쓴다. 연결 확인 결제는 `u_smoke_000001` 고정이다
