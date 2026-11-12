# M5. 운영자 피드백 루프 · 부하 테스트

> 상태: Planned · 작성: 2026-11-12 · 관련: [overview §9](../architecture/overview.md#9-로드맵), [F001 §4.2 · §6 · §7.3 · §8 · §10](../design/F001-amount-anomaly-detection.md), ADR 0005 · 0011 · 0017 · 선행: [M3](M3-alert.md) · [M4](M4-quality.md)

## 목표

**운영자가 `LEGIT`으로 판정한 거래가 baseline에 다시 들어가고, 목표 처리량에서 유실 없이 돈다.**

## 완료 기준 (DoD)

- [ ] 운영자가 케이스에 레이블을 달면 `fds.alert-case.labeled.v1`이 나가고(outbox), detection이 `LEGIT` 거래를 pending에서 baseline으로 옮긴다 (F001 §4.2 · §7.3).
- [ ] 레이블 반영은 snapshot에 의존하지 않는 멱등 명령만 쓴다. 같은 이벤트가 다시 와도 결과가 같다 (ADR-0011, `eventId` 기준 멱등).
- [ ] 프로필을 갱신하는 곳은 여전히 detection-service 하나다 (불변식 1).
- [ ] 지속 100 TPS · 버스트 500 TPS(1분)에서 F001 §10 지연 목표를 통과한다.
- [ ] Redis · Kafka를 재시작해도 유실이 0이다 (처리 완료 전 offset 미커밋, F001 §10 내구성).
- [ ] Redis 유실 뒤 `evaluation`에서 프로필을 재구성할 수 있다 (F001 §6.1).

## 단계 파일 (M5를 시작할 때 쓴다)

| # | 파일(예정) | 내용 | 선행 |
|---|---|---|---|
| 01 | `M5/01-label-contract.md` | contracts `AlertCaseLabeledV1` + 스냅샷, `event_outbox` 마이그레이션 | - |
| 02 | `M5/02-label-api.md` | alert-service 레이블 API(WebAdapter), outbox relay, gateway 라우트, 운영자 인증 | 01 |
| 03 | `M5/03-label-apply.md` | detection 레이블 반영 리스너 + 핸들러(멱등 명령 배치) | 01 |
| 04 | `M5/04-pending-policy.md` | pending 거래 자동 승격 정책 | 03 |
| 05 | `M5/05-profile-rebuild.md` | `evaluation` → 프로필 재구성 배치 | - |
| 06 | `M5/06-load-test.md` | 부하 · 내구성 테스트, `mem_limit` 재확인 (ADR-0008) | 02 · 03 |

## 먼저 정할 설계 (코드보다 문서)

| # | 항목 | 어디에 |
|---|---|---|
| 1 | **overview §9의 M5 "룰 hot-reload"는 ADR-0017 · CLAUDE.md("룰셋은 기동 때 한 번 적용하고, 바꾸려면 재배포한다")와 어긋난다.** 로드맵에서 빼거나 ADR-0017을 개정한다. 정해질 때까지 이 마일스톤의 범위에 넣지 않는다 | overview §9, ADR-0017 · 0012 |
| 2 | pending 거래 자동 승격 정책 | F001 §12 #4 |
| 3 | 운영자 인증 방식과 gateway에서의 위치 | overview §8 |
| 4 | 부하 테스트 도구와 환경(홈서버 N100 · 공유 인프라에 주는 영향) | F001 §10, ADR-0008 |

## M5에서 하지 않는 것

- 금액 이외의 탐지(F001 §1.2 비목표)
- 서비스 추가. 새 기능은 기존 서비스 중 어디에 속하는지 먼저 본다 (CLAUDE.md)
