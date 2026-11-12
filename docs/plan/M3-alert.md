# M3. alert-service: 케이스 저장 · 중복 억제 · 알림 발송

> 상태: Planned · 작성: 2026-11-12 · 관련: [overview §9](../architecture/overview.md#9-로드맵), [F001 §5.5 · §6.3 · §7.2](../design/F001-amount-anomaly-detection.md), ADR 0003 · 0006 · 0009 · 0014 · 선행: [M2](M2-detection.md)

## 목표

**`fds.alert.raised.v1`을 받아 알림 케이스로 저장하고, 중복을 흡수하고, 운영자에게 알린다.**
"알림 1건 = 케이스 1건"이 재처리 · 재배포에도 지켜지는 것이 이 마일스톤의 기준이다.

## 완료 기준 (DoD)

- [ ] 같은 `alertId`가 다시 와도 `alert` 행은 하나다 (UNIQUE가 흡수, 불변식 4).
- [ ] cooldown(10분) 안의 같은 사용자 · 같은 대표 룰 알림은 한 케이스로 병합되고 `alert` 행은 각각 남는다 (F001 §5.5 · §6.3).
- [ ] 멱등 기록과 케이스 변경이 같은 트랜잭션이다 (`TransactionPort.write`).
- [ ] 알림 발송은 `notification_outbox`에 같은 트랜잭션으로 적고 relay가 보낸다. 발송 실패가 케이스 저장을 되돌리지 않는다.
- [ ] `NotificationPort`의 Logging adapter로 알림이 로그에 남는다.
- [ ] 종단 확인 4단계: 봇의 이상 거래 → detection 평가 → `fds.alert.raised.v1` → alert-service 케이스 · 알림.
- [ ] gateway가 alert-service 조회 API로 라우팅한다 (`fds.services.alert.url`, ADR-0014).

## 단계 파일 (M3를 시작할 때 쓴다)

| # | 파일(예정) | 내용 | 선행 |
|---|---|---|---|
| 01 | `M3/01-schema.md` | `infra/db/alert-service/V*.sql`(`alert_case` · `alert` · `notification_outbox`), 용어집 점검 | - |
| 02 | `M3/02-domain.md` | 케이스 모델, 병합 규칙(cooldown · 대표 룰), 상태 | 01 |
| 03 | `M3/03-persistence.md` | Table + 어댑터 + 왕복 테스트, UNIQUE 경합 판별 | 01 |
| 04 | `M3/04-listener-handler.md` | 알림 리스너(`runBlocking` 경계), 케이스 생성 · 병합 핸들러, 멱등 | 02 · 03 |
| 05 | `M3/05-outbox-notification.md` | outbox relay, `NotificationPort` + Logging adapter | 04 |
| 06 | `M3/06-query-api.md` | 케이스 조회 API(WebAdapter), gateway 라우트 | 03 |
| 07 | `M3/07-e2e.md` | 홈서버 배포, 종단 확인 4단계 | 05 · 06 |

## 먼저 정할 설계 (코드보다 문서)

| # | 항목 | 어디에 |
|---|---|---|
| 1 | 알림 adapter를 Logging 다음에 무엇으로 둘지 (Slack / Discord / …). M3는 Port + Logging으로 끝낼 수 있다 | F001 §12 #1 |
| 2 | 조회 API의 범위(목록 · 상세 · 필터)와 경로. 운영자 인증은 M3 이후다 | F001 §6.3, overview §8 |
| 3 | outbox relay 방식(주기 polling · 묶음 크기 · 실패 재시도) | F001 §6.3 |
| 4 | UNIQUE 경합 판별: fake-pg처럼 `insertIgnore` 0행으로 볼지, `write { }` 밖에서 `ConstraintViolations.nameOf`로 볼지 | code-convention §3.3 |

## M3에서 하지 않는 것

- 운영자 피드백(레이블) API와 `fds.alert-case.labeled.v1` 발행 (M5)
- 운영자 인증
- detection-service로의 HTTP 호출 (상태 변경은 메시지로만)
