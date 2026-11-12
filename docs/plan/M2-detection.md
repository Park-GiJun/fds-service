# M2. detection-service: 지출 프로필 + R-AMT-001

> 상태: Planned · 작성: 2026-11-12 · 관련: [overview §9](../architecture/overview.md#9-로드맵), [F001 §3~§8 · §11](../design/F001-amount-anomaly-detection.md), ADR 0004 · 0005 · 0009 · 0010 · 0011 · 0012 · 선행: [M0](M0-bootstrap.md) · [M1](M1-traffic-bot.md)

## 목표

**detection-service가 승인 이벤트를 받아 사용자 개인 baseline과 비교하고, 벗어난 거래를 `fds.alert.raised.v1`로 낸다.**
룰은 R-AMT-001(MaxRatio) 하나다. 이 마일스톤의 본체는 룰이 아니라 **탐지 정합성 불변식 1~7**(CLAUDE.md)을 코드와 테스트로 고정하는 일이다.

## 완료 기준 (DoD)

- [ ] 봇의 `SPIKE_10X` 실행에서 주입한 거래가 `fds.alert.raised.v1`로 나온다 (토픽에서 확인, alert-service 없이).
- [ ] 처리 순서(멱등 체크 → 평가 → evaluation 기록 → 알림 발행 ack → 프로필 갱신 + processed → offset ack)가 application 테스트로 고정되어 있다 (F001 §8).
- [ ] 같은 envelope를 두 번 넣어도 알림은 1건이고, 사용자 내 `approvedAt` 역순 레코드도 같은 판정이다 (통합 테스트, 레코드를 토픽에 직접 넣는다, F001 §11).
- [ ] Redis · DB가 죽으면 평가를 건너뛰지 않는다 (재시도 · pause). 인프라 장애는 DLT로 가지 않는다 (불변식 5).
- [ ] 이상 판정 거래는 baseline에 들어가지 않고 pending에 남는다 (불변식 3).
- [ ] `evaluate(txn, profileSnapshot, ruleSet)`는 순수 함수이고 property-based 테스트가 있다 (불변식 6).
- [ ] `fds.rules.version` 없이 임계값이 바뀌면 기동을 거부한다 (`rule_set` 대장 해시 대조, ADR-0012).
- [ ] `sim.ground-truth.recorded.v1`을 구독하지 않는다 (불변식 7, Konsist 또는 리뷰).

## 단계 파일 (M2를 시작할 때 쓴다)

| # | 파일(예정) | 내용 | 선행 |
|---|---|---|---|
| 01 | `M2/01-contract-schema.md` | contracts `AlertRaisedV1` + 스냅샷(F001 §7.2), `infra/db/detection-service/V*.sql`(`evaluation` · `rule_set`), 용어집 점검 | - |
| 02 | `M2/02-domain.md` | 지출 프로필 snapshot, baseline feature(`n` · `spanDays` · `max`), 자격, `evaluate`, 룰셋 · `ruleSetVersion`, 결정적 `alertId`(UUIDv5) | 01 |
| 03 | `M2/03-profile-cache.md` | Redisson 프로필 어댑터: 읽기, `RBatch(IN_MEMORY_ATOMIC)` 갱신 + processed 마킹 (F001 §6.1, ADR-0010 · 0011) | M0 S7 |
| 04 | `M2/04-persistence.md` | `EvaluationTable` · `RuleSetTable` + 왕복 테스트, 룰셋 대장 대조 | 01 |
| 05 | `M2/05-message.md` | 승인 이벤트 리스너(`runBlocking` 경계, MANUAL ack, ADR-0009), 알림 발행 포트(ack 대기), 오류 분류(재시도 · DLT · pause) | 02 |
| 06 | `M2/06-handler.md` | 평가 핸들러: 처리 순서, 지연 도착 · 통화 skip(F001 §5.5), metric | 03 · 04 · 05 |
| 07 | `M2/07-integration.md` | 소비자 견고성 통합 테스트, 홈서버 배포, 봇 `SPIKE_10X` 실행으로 확인 | 06 · M1 |

## 먼저 정할 설계 (코드보다 문서)

| # | 항목 | 어디에 |
|---|---|---|
| 1 | M0 스파이크 S7 결과로 ADR-0010(Redisson 원자 배치)을 확정한다. 실패하면 프로필 저장 방식이 바뀌어 03이 달라진다 | ADR-0010 · F001 §6.1 |
| 2 | M2는 R-AMT-001만 넣는다. 심각도 `HIGH`는 R-AMT-002가 있어야 나오므로(F001 §5.3) M2의 알림은 `MEDIUM`뿐이다. 이 중간 상태를 룰셋 버전 1로 둘지 정한다 | F001 §5.2 · §5.3, ADR-0012 |
| 3 | 통합 테스트의 Kafka · Redis를 무엇으로 띄울지 (Testcontainers / 로컬 compose). F001 §11은 Testcontainers를 적는다 | F001 §11, code-convention 테스트 절 |
| 4 | 인프라 장애 때 컨테이너 pause를 누가 풀지 (백오프 무한 재시도만 / 수동 resume) | F001 §8 |

## M2에서 하지 않는 것

- alert-service (M3). 알림은 토픽에 쌓이기만 한다
- R-AMT-002 · R-AMT-003 (M4)
- 레이블 반영 리스너(`fds.alert-case.labeled.v1`), pending 승격, 프로필 재구성 배치 (M5)
- 다른 서비스 HTTP 호출. F001에는 서비스 간 동기 호출이 없다
