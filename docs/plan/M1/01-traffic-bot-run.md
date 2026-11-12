# M1-01. traffic-bot 시나리오 실행

> 근거: [SIM001 §2~§5 · §8.2](../../design/SIM001-traffic-simulation.md). 선행: [M0-01](../M0/01-fake-pg-approval.md)(fake-pg 승인 API · 봇 승인 클라이언트 · 종단 확인 2단계).
> 끝나면: 종단 확인 3단계(Discord `/sim run <시나리오>` → 봇이 거래열을 fake-pg에 보내고 따라잡기 후 끝난다. 실행 중 두 번째 요청은 대기열에 쌓인다)가 닫힌다.
> 순서: 미결 결정(2 · 3) → domain(1) → 핸들러(4 · 5) → 발행(6) → 제어 API(7) → Discord(8) → 종단 확인(9) → 공개 경로 · 배포 · 화면 · Slack(10~13).

이미 있는 것: Discord `/echo` · `/carry` · `/pay`, `POST /api/sim/echo` · `POST /api/sim/carry` · `POST /api/sim/payments`, 콘솔(`frontend/`: 셸 · 디자인 시스템 · 연결 확인 · 실행 현황 자리), fake-pg 승인 클라이언트(`PaymentCommandClientPort`), domain 모델 일부(`Persona` · `PersonaSpecModel` · `RunSpecModel` · `RunStatus` · `EligibilityRule`).

## 단계

- [ ] 1. domain: `SimulationClock` · `RunRandom` · `IdempotencyKeys`(`dcadef0` 참고)와 persona · user · scenario · payment · run 모델 (SIM001 §8.2). 같은 seed → 같은 거래열 테스트 (사용자)
- [ ] 2. 봇 제어 API 필드 이름 확정: SIM001 §5.1 필드 표에서 시작하고, 콘솔(`frontend/`)의 `api/SimApi` · `model/`과 같은 PR에서 맞춘다 (사용자 결정, Claude 문서)
- [ ] 3. §5.6 미결 중 이 단계에 필요한 것부터 정한다: §5.1 전체 명세 실행과의 관계, 시나리오 실행 HTTP 경로, 채팅 adapter 3초 응답 제한 (사용자 결정, Claude 문서)
- [ ] 4. 실행 제어 핸들러: 실행 하나 보장, 대기열(`RunQueue`) 넣기 · 꺼내기 · 취소를 원자적으로, 상한 초과 409, 상태 전이 (§5.1 · §5.6) (사용자)
- [ ] 5. 거래 생성 · 전송 핸들러: 따라잡기, 사용자별 순서(§2.5), 처리량 상한, 작업자, 503 · timeout 같은 키 재시도, 재시도 소진 · 400 · 422 → `FAILED` (§2 · §5.1) (사용자)
- [ ] 6. 정답(`sim.ground-truth.recorded.v1`) · 실행 명세(`sim.run.started.v1`) 발행 포트 + 어댑터 (§4.2 · §5.3) (사용자)
- [ ] 7. 제어 API web: `GET /api/sim/runs/current` 등 3에서 정한 경로 (§5.1) (사용자)
- [ ] 8. Discord `run` · `status` · `cancel` 명령 (§5.5 · §5.6). adapter는 커맨드로 바꿔 UseCase만 부른다 (사용자)
- [ ] 9. 종단 확인 3단계 (사용자 실행, Claude 기록)
- [ ] 9-1. 연결 확인 결제를 지운다: `RequestSmokePaymentUseCase` · `/pay` · `POST /api/sim/payments` · `sim.smoke-payment.*` · 용어집 `SmokePayment`. 승인 포트와 클라이언트는 남긴다 (SIM001 §5.5) (사용자, Claude 문서)
- [ ] 10. 콘솔 인증 결정: 호스트 nginx Basic / `lab-server` 로그인 재사용 / 콘솔 자체 로그인. **12보다 먼저다** (실행 제어가 공개 주소에 열리기 전, SIM001 §5.2) (사용자 결정)
- [x] 11. 콘솔 배포: `deploy/docker-compose.yml`의 `console`(nginx, `fds-net`, `127.0.0.1:19330`, `mem_limit` 64m), Jenkins `SERVICE=console`, 호스트 nginx `fds.gijun.net`(`deploy/nginx/fds.gijun.net.conf`) (Claude)
- [x] 11-1. DNS에 `fds.gijun.net` A 레코드 추가. 서버 안에서는 열리지만 공용 DNS에는 아직 레코드가 없다 (사용자)
- [x] 11-2. Jenkins `fds-service` 잡을 한 번 돌려 봇을 새 코드로 올린다(`POST /api/sim/carry`). 그 전까지 콘솔의 Carry는 실패한다. M0-01 3단계(Jenkins Secret의 `FAKEPG_DB` · `DB_USERNAME` · `DB_PASSWORD`)가 먼저다 (사용자)
- [ ] 12. 콘솔 화면: `/sim/scenarios`(실행 요청 · 대기열 · 취소) · `/sim/runs`(진행 카운터)를 7의 API에 붙이고 종단 확인 (SIM001 §5.4) (사용자, 요청하면 Claude)
- [ ] 13. Slack adapter (`inbound/slack`). 연결 방식 · 라이브러리 · env 이름을 먼저 정한다 (SIM001 §5.6 미결)

## 확인 기준

이전 구현(seed 42, 사용자 200, 90일 따라잡기, 로컬)에서 통과한 것을 비교 기준으로 쓴다.

- 승인 12,067건, 정답과 거래가 1:1, 원장 `AUTHORIZED` 수 = `PUBLISHED` 수
- 사용자별 파티션 고정, 사용자별 `approvedAt` 역전 0
- `SPIKE_10X` 금액이 직전 90일 최대치의 8.2~12.3배
- 관찰: 따라잡기 처리량이 약 150 tps였다(설정 500, Windows 로컬). 사용자 1만 명이면 1시간이 넘는다. 시나리오 실행 기본 1천 명(§5.6)이면 약 7분이다
