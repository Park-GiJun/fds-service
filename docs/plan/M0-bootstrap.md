# M0. 저장소 골격 · 플랫폼 기동 · 기술 리스크 제거

> 상태: Ready · 작성: 2026-10-16 · 관련: [overview §9](../architecture/overview.md#9-로드맵), ADR 0001 · 0003 · 0006 · 0007 · 0008 · 0009 · 0014 · 0017 · 0018

## 목표

**M0이 끝나면 "도메인 코드만 쓰면 되는 상태"여야 한다.** M1부터는 빌드, 설정, 인프라, 라이브러리 호환 문제로 멈추지 않는 것이 목표다.
절반은 골격 작성이고, 나머지 절반은 **스파이크로 ADR의 "M0에서 확인" 항목을 모두 닫는 일**이다.

## 계획 문서 쓰는 법

- 이 파일은 목표 · 완료 기준 · 스파이크 결과 · 단계 파일 순서만 둔다.
- 할 일은 **단계 파일**(`M0/<NN>-<slug>.md`)에 step by step 체크박스로 둔다. 단계를 끝내면 그 파일의 체크만 고친다.
- 설계 문서(design · ADR · conventions)에는 진행 상황을 적지 않는다. 결정이 바뀔 때만 고친다. 이력은 git과 `history/`에 있다.
- 각 단계에 누가 하는지 적는다: **(사용자)** 코드, **(Claude)** 문서 · 리뷰 · 스캐폴드.

## 완료 기준 (DoD)

- [ ] `./gradlew build`가 전체 모듈에서 통과한다 (빈 모듈 포함, Konsist 테스트 포함). → [02](M0/02-platform.md)
- [ ] 홈서버에서 `api-gateway`, `hello-service`(스파이크용)가 떠 있고, gateway가 고정 URL(`fds.services.<svc>.url`)로 hello-service에 라우팅한다. → [02](M0/02-platform.md)
- [ ] Grafana(Tempo)에서 HTTP trace와 `producer → consumer` Kafka trace가 보이고, Loki에서 같은 `traceId`로 로그가 묶인다. HTTP(`traffic-bot → fake-pg`)는 S1에서 확인했다. Kafka는 S5다. → [02](M0/02-platform.md)
- [ ] 스파이크 S1~S7의 결과가 아래 표에 있고, 영향받는 ADR이 갱신되어 있다. → [02](M0/02-platform.md)
- [x] 스파이크용 코드는 삭제했거나 `spike/`로 격리해서 M1 코드와 섞이지 않는다.
- [ ] **fake-pg**: curl 결제 요청 → `payment.transaction.authorized.v1`에 이벤트가 쌓이고, 같은 `Idempotency-Key`로 다시 보내면 같은 `txnId`가 돌아온다. 이벤트 JSON이 contracts 스냅샷과 같다. → [01](M0/01-fake-pg-approval.md)
- [ ] **종단 확인 2단계**: traffic-bot의 연결 확인 결제(Discord `/pay` · `POST /api/sim/payments`)가 fake-pg 승인 1건을 만들고 토픽에 레코드 1건이 쌓인다. → [01](M0/01-fake-pg-approval.md)

## 단계 파일 (이 순서로 진행)

| # | 파일 | 내용 | 선행 |
|---|---|---|---|
| 01 | [M0/01-fake-pg-approval.md](M0/01-fake-pg-approval.md) | fake-pg 승인 API, 봇 → fake-pg 승인 1건 (종단 확인 2단계) | - |
| 02 | [M0/02-platform.md](M0/02-platform.md) | Konsist, `fds-common.yml`, gateway · hello-service, shared 공통 400, infra/db, 배포 마무리, 스파이크 S2 · S5 · S6 · S7, 정리 | 01과 병렬 가능 (S5만 01의 10단계 뒤) |

- 종단 확인은 단계마다 앞 단계가 실제로 동작하는 것을 본 뒤 넘어간다. 1단계(Discord `/echo`)와 1.5단계(Discord `/carry` → fake-pg `POST /v1/echo`)는 끝났다. 2단계(승인 1건)까지가 M0다.
- 종단 확인 3단계(Discord `/sim run` 시나리오 실행)는 [M1](M1-traffic-bot.md), 4단계(이상 거래 → detection 평가 → `fds.alert.raised.v1` → alert-service 알림 수신)는 [M2](M2-detection.md) · [M3](M3-alert.md)다.
- 다음 마일스톤: [M1](M1-traffic-bot.md) → [M2](M2-detection.md) → [M3](M3-alert.md) → [M4](M4-quality.md) → [M5](M5-feedback.md) (overview §9).

## 스파이크

각 스파이크는 통과 기준이 명확해야 한다. 실패해도 괜찮다. 실패하면 대안을 정하고 ADR을 갱신하는 것까지가 M0 범위다.

| # | 검증 | 통과 기준 | 실패 시 | 결과 |
|---|---|---|---|---|
| **S1** | Micrometer Tracing(OTel) + WebFlux + coroutine (ADR-0018) | ① `suspend` 핸들러 → `WebClient` 호출이 한 trace로 이어진다(`/carry`에서 두 앱 traceId가 같다) ② 로그 MDC에 `traceId`가 찍힌다 ③ Discord 입구에서 연 observation이 이어진다 | 끊기는 구간을 기록하고 `txnId` MDC로 잇는다 (overview §7) | **통과** (2026-11-07). Tempo에 `sim.discord.command` → `http post` → `http post /v1/echo` 한 trace. HTTP suspend 핸들러는 Spring 7이 MDC를 잇고, Discord 입구는 `TraceIds.coroutineContextOf`. ADR-0018 반영 |
| **S2** | Exposed 1.5 R2DBC + Boot 4.1 + coroutines override | ① 표 왕복 테스트 통과 ② 이벤트 루프에서 첫 쿼리 시 블로킹 경고가 없다 (BlockHound 또는 로그) ③ 트랜잭션 블록 예외 시 1회만 실행된다 | ADR-0006 재검토 | ① 확인(fake-pg `PaymentLedgerTableTest`, embedded-postgres 왕복 · UNIQUE · CHECK). ③ 확인(`libs/shared` `ExposedDatabases` 테스트). ② 남음 |
| **S3** | spring-kafka `suspend` 리스너 + MANUAL ack | ① 2파티션 × 키 100개 × 각 50건 → 키별 순서 100% 유지 ② 처리 중 kill하면 미ack 레코드만 재수신 ③ `asyncAcks` 동작 확인 | 리스너 안 `runBlocking` 경계 방식으로 전환 | **suspend 실패 → runBlocking 경계로 확정** (2026-10-18). suspend: 키 순서 위반 2122/5000. runBlocking: 위반 0. 크래시 후 유실 0, MANUAL 중복 961(poll 묶음 커밋) · MANUAL_IMMEDIATE 중복 0이지만 처리량 1/2.7 → MANUAL 유지. asyncAcks=false. ADR-0009 · CLAUDE.md · code-convention §3.3 · §5 반영 |
| **S5** | Kafka trace 전파 | producer와 consumer가 Tempo에서 한 trace로 이어진다 (spring-kafka observation, `traceparent` 레코드 헤더) | `txnId` MDC 상관관계 로그만으로 운영 (overview §7) | |
| **S6** | N100 메모리 실측 | gateway + hello-service 기동 후 RSS 측정, `mem_limit` 초안 확정 | ADR-0008 리스크 대응 (Gateway를 M3로 미루는 등) | |
| **S7** | Redisson + Boot 4.1 + 코루틴 | ① `RBatch(IN_MEMORY_ATOMIC)`: EXEC 전 연결이 끊기면 아무것도 반영되지 않는다 / 명령 하나가 오류를 내면 나머지가 어떻게 되는지 기록 / 같은 배치를 두 번 보내도 결과가 같다 / `removeRangeByRank(0, -501)`이 500개 이하에서 아무것도 지우지 않는다 (ADR-0011) ② async API를 `await()`로 써도 이벤트 루프 블로킹 경고가 없다 ③ 사용자 1만 명 프로필 갱신 p99 측정 | ADR-0010 재검토 (예: 키 하나에 직렬화한 프로필을 `RBucket`으로 통째로 저장) | |

- 우선순위: S7 → S2 → S5 → S6. S3은 F001 정합성(ADR-0005 userId 직렬 처리, F001 §8 처리 후 ack)이 그대로 기대는 부분이라 가장 꼼꼼하게 봤다.
- S4(Config Server)는 ADR-0017로 없앴다.

## M0에서 하지 않는 것

- 도메인 모델, 룰, 테이블 (M1~M3). 단 fake-pg 결제 승인 · 이벤트 발행과 봇의 연결 확인 결제 1건은 M0으로 앞당겼다 (모든 흐름의 출발점이라 S5를 실제 이벤트로 돌릴 수 있다)
- 봇의 시나리오 실행 · 제어 API · 대기열 (M1)
- 소비자 멱등 처리 기반(`processed_event` 사용처) — 서비스 구현(M2 · M3) 때
- 운영자 인증, 알림 adapter
