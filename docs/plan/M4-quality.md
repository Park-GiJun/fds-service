# M4. R-AMT-002 · cold-start · 품질 리포트

> 상태: Planned · 작성: 2026-11-12 · 관련: [overview §9](../architecture/overview.md#9-로드맵), [F001 §5 · §9 · §10](../design/F001-amount-anomaly-detection.md), [SIM001 §7](../design/SIM001-traffic-simulation.md), ADR 0012 · 선행: [M1](M1-traffic-bot.md) · [M2](M2-detection.md) · [M3](M3-alert.md)

## 목표

**룰을 다 넣고(R-AMT-002 RobustZ · R-AMT-003 ColdStart), 그 룰이 얼마나 맞는지를 숫자로 본다.**
임계값을 바꾸는 PR에 before/after 리포트를 붙일 수 있는 상태가 된다.

## 완료 기준 (DoD)

- [ ] R-AMT-002 · R-AMT-003과 심각도(`HIGH` · `MEDIUM` · `LOW`)가 F001 §5.2 · §5.3대로 판정된다. §5.4 계산 예시가 테스트로 있다.
- [ ] `simulation/quality-report`가 `reports/<runId>.md` · `.json`을 쓴다: 시나리오별 precision · recall, `NORMAL` 오탐률, 룰별 기여도, 탐지 지연 p50 · p99 (SIM001 §7.4).
- [ ] 로컬 `infra/compose.yaml`에서 같은 seed로 두 번 실행한 리포트가 같다 (SIM001 §7.5).
- [ ] F001 §10 정확도 목표(`SPIKE_10X` recall ≥ 0.95, `NORMAL` 오탐률 ≤ 0.5%)를 리포트로 확인하고, 못 미치면 임계값을 보정한다 (F001 §12 #5).
- [ ] 임계값을 바꾼 PR에 `fds.rules.version` 증가와 before/after 리포트가 붙어 있다 (ADR-0012).
- [ ] FDS 서비스는 여전히 정답 토픽을 구독하지 않는다 (불변식 7).

## 단계 파일 (M4를 시작할 때 쓴다)

| # | 파일(예정) | 내용 | 선행 |
|---|---|---|---|
| 01 | `M4/01-rules.md` | baseline feature `medLn` · `madLn`, R-AMT-002 · R-AMT-003, 심각도, 룰셋 버전 올리기 | - |
| 02 | `M4/02-quality-report.md` | `simulation/quality-report` 모듈(순수 Kotlin CLI, `assign()`으로 읽고 offset 미커밋), 채점 · 출력 | - |
| 03 | `M4/03-local-quality-run.md` | 로컬 compose가 DB · 롤 · 마이그레이션 · 토픽을 기동 때 만들게 하고, 품질 실행 절차를 적는다 | 02 |
| 04 | `M4/04-tuning.md` | 리포트로 임계값 보정, before/after 첨부 | 01 · 03 |
| 05 | `M4/05-reset-script.md` | 홈서버 초기화 스크립트 `infra/sim/reset-fds-state.sh` (보조, SIM001 §7.5 R1) | - |

## 먼저 정할 설계 (코드보다 문서)

| # | 항목 | 어디에 |
|---|---|---|
| 1 | 품질 실행의 명세: 사용자 수 · 시나리오 수량 · `REALTIME` 구간 길이. 탐지 지연은 `REALTIME`에서만 재므로(SIM001 §7.4) M1의 "전체 명세 실행을 남길지" 결정에 달려 있다 | SIM001 §5.6 · §7 |
| 2 | 정답 없는 알림(`UNKNOWN`)과 실행 중 룰셋 버전이 섞인 경우의 리포트 표기 | SIM001 §4.2 · §7.4 |
| 3 | `quality-report` 모듈의 빌드 플러그인(`fds.kotlin` + `application`)과 Kafka 클라이언트 의존 | SIM001 §7.1, `build-logic` |

## M4에서 하지 않는 것

- 운영자 피드백 루프, 부하 테스트 (M5)
- FDS DB를 리포트에서 읽는 것 (DB-per-service, SIM001 §7.2)
- 품질 리포트를 상주 서비스로 만드는 것
