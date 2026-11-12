# M1. traffic-bot 시나리오 실행 · 제어

> 상태: Planned · 작성: 2026-11-12 · 관련: [overview §9](../architecture/overview.md#9-로드맵), [SIM001 §2~§5 · §8.2](../design/SIM001-traffic-simulation.md), ADR 0013 · 0016 · 선행: [M0](M0-bootstrap.md)

## 목표

**봇이 seed로 재현되는 거래열을 fake-pg에 보내고, 제어 클라이언트로 시나리오 실행을 돌릴 수 있다.**
M2부터 detection이 받는 입력이 손으로 넣은 거래가 아니라 페르소나 분포 · 주입 계획대로 만든 거래열이 된다.

## 완료 기준 (DoD)

- [ ] 같은 seed면 같은 거래열이 나온다 (domain 테스트, SIM001 §2.3).
- [ ] 종단 확인 3단계: Discord `/sim run <시나리오>` → 봇이 거래열을 fake-pg에 보내고 따라잡기 후 끝난다. 실행 중 두 번째 요청은 대기열에 쌓인다. → [01](M1/01-traffic-bot-run.md)
- [ ] 이전 구현의 확인 기준(승인 수 = 정답 수, 사용자별 `approvedAt` 역전 0, `SPIKE_10X` 배수 범위)을 통과한다. → [01](M1/01-traffic-bot-run.md) 확인 기준
- [ ] 정답(`sim.ground-truth.recorded.v1`) · 실행 명세(`sim.run.started.v1`)가 contracts 스냅샷과 같은 모양으로 발행된다.
- [ ] 연결 확인 결제(`/pay` · `POST /api/sim/payments`)를 지웠다.
- [ ] 봇과 콘솔이 홈서버에 떠 있다. 봇은 호스트에 포트를 열지 않고 콘솔은 `https://fds.gijun.net`으로 열려 있다 (SIM001 §5.2).
- [ ] 콘솔의 시나리오 실행 · 실행 현황 화면이 제어 API로 동작한다 (SIM001 §5.4).

## 단계 파일

| # | 파일 | 내용 | 선행 |
|---|---|---|---|
| 01 | [M1/01-traffic-bot-run.md](M1/01-traffic-bot-run.md) | domain, 실행 제어 · 대기열, 거래 생성 · 전송, 정답 · 실행 명세 발행, 제어 API, Discord 실행(종단 확인 3단계), 공개 경로 · 배포 · 화면 · Slack | M0-01 |

## 먼저 정할 설계 (코드보다 문서)

| # | 항목 | 어디에 | 막는 단계 |
|---|---|---|---|
| 1 | §5.1 전체 명세 실행 · rate · 즉석 주입 · `REALTIME` 구간을 남길지. overview §9의 M1 완료 기준("90일 따라잡기 후 실시간으로 전환")과 §5.6("따라잡기가 끝나면 실행을 끝낸다")이 이 결정에 따라 맞춰진다 | SIM001 §5.6 미결 표 → §5.1 · §5.4, overview §9 | 01의 3 · 4 · 7 |
| 2 | 시나리오 실행 HTTP 경로와 §5.1 필드 이름 (콘솔 `frontend/`의 `api/` · `model/`과 같은 PR에서 맞춘다) | SIM001 §5.1 · §5.6 | 01의 2 · 7 |
| 3 | 채팅 adapter의 3초 응답 제한 (먼저 ack하고 adapter 소유 scope에서 UseCase 호출) | SIM001 §5.6 미결 표 | 01의 8 |
| 4 | 실행 완료 · 실패 알림을 요청 채널로 보낼지 | SIM001 §5.6 미결 표 | 01의 8 |
| 5 | UUIDv7을 만드는 방법을 하나로: §8.2는 `runId`를 `kotlin.uuid.Uuid`로 만든다고 적고, envelope `eventId`는 `libs/shared` `UuidV7Generator`다(naming §10). 봇의 `runId` · `eventId`를 어느 쪽으로 만들지 정한다 | SIM001 §8.2 | 01의 1 · 6 |
| 6 | 콘솔 인증 (호스트 nginx Basic / `lab-server` 로그인 재사용 / 콘솔 자체 로그인). 실행 제어 API를 콘솔에 붙이기 전에 정한다 | SIM001 §5.2 | 01의 10 · 12 |
| 7 | Slack 연결 방식 · 라이브러리 · env 이름 | SIM001 §5.6 미결 표 | 01의 13 |

## M1에서 하지 않는 것

- 품질 리포트(`simulation/quality-report`) — M4
- FDS 서비스 코드 (detection · alert) — M2 · M3. FDS에 시뮬레이션 전용 분기를 넣지 않는다
- fake-pg 변경. 승인 API는 M0에서 끝낸다 (SIM001 §6.2)
