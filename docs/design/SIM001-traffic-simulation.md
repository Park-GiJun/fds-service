# SIM001. 트래픽 시뮬레이션 (traffic-bot · fake-pg)

> 상태: Draft · 작성: 2026-10-18 · 관련: [F001 §9](F001-amount-anomaly-detection.md#9-품질-측정-봇-ground-truth), [ADR-0013](../adr/0013-spring-hexagonal-for-simulation.md) · [ADR-0016](../adr/0016-back-to-spring-for-simulation.md)

FDS 바깥 시스템(봇, 가짜 PG)의 설계 문서다. FDS 서비스는 이 문서의 어떤 사정도 알면 안 된다. **FDS 코드에 시뮬레이션 전용 분기를 넣지 않는다.**
이 문서는 정해진 최종 모습만 담는다. 구현 진행은 [docs/plan/](../plan/)에, 결정 이력은 ADR과 git에 있다.

## 1. 범위

| 절 | 내용 | 상태 |
|---|---|---|
| §2 | 시뮬레이션 시계와 콜드스타트 (따라잡기 구간) | 결정됨 |
| §3 | 페르소나와 금액 분포 | 결정됨 |
| §4 | 시나리오 주입과 정답 발행 시점 (시나리오 목록은 F001 §9) | 결정됨 |
| §5 | 제어 API, 실행 명세(`sim.run.started.v1`), 콘솔(§5.4), 채팅 제어 클라이언트(§5.5), 시나리오 실행과 대기열(§5.6) | 결정됨. §5.2 공개 경로와 §5.6 미결 표가 남아 있다 |
| §6 | fake-pg 결제 API, 승인–발행 정합성 (장애 주입 없음, §6.2) | 결정됨 |
| §7 | 품질 리포트 (`simulation/quality-report`), 실행 간 FDS 상태 초기화 | 결정됨 |
| §8 | 시뮬레이션 앱 내부 구조 (헥사고날, ADR-0013) | 결정됨 |

## 2. 시뮬레이션 시계와 콜드스타트

### 2.1 문제
개인 baseline 자격은 `n ≥ 10` 그리고 `spanDays ≥ 7`이고, 둘 다 이벤트 시각(`approvedAt`)으로 잰다 (F001 §5.2).
봇을 실시간으로만 돌리면 첫 7일 동안 R-AMT-001/002가 한 번도 걸리지 않는다. `DRIFT` 시나리오는 이벤트 시각으로 4주가 필요하다.
품질 리포트 한 번에 몇 주가 걸리고, Redis를 비우거나 seed를 바꿀 때마다 다시 기다려야 한다.

### 2.2 결정: 과거에서 출발해 현재를 따라잡는 가상 시계
봇은 자기 **가상 시계**(`SimulationClock`)로 거래 시각을 정한다. 실행은 두 구간으로 나뉜다.

| 구간 (`SimulationPhase`) | 가상 시계 | 거래 발행 |
|---|---|---|
| `CATCH_UP` | 시작 시각 `T0 − 90일`에서 출발. 다음 거래 시각으로 **기다리지 않고 바로** 넘어간다 | 처리량 상한 `catch-up-tps`(기본 500)까지 최대한 빠르게 |
| `REALTIME` | 가상 시계가 벽시계를 따라잡은 순간부터 벽시계와 같다 | 제어 API의 rate대로 |

- `T0`는 봇 실행 시작 시각이다. 따라잡기 길이는 F001의 관측 윈도우 `W`와 같은 **90일**이다.
- 가상 시계는 **절대 벽시계를 앞지르지 않는다.** 미래의 `approvedAt`은 만들지 않는다.
- 시나리오(`SPIKE_10X`, `DRIFT`, `COLD_LARGE` …)는 따라잡기 구간에도 주입한다. 4주짜리 `DRIFT`도 따라잡기 동안 끝난다.
- 규모 감: 사용자 1만 명 × 90일 60건 = 60만 건. 500 TPS면 약 20분이다. 이 구간이 그대로 버스트 부하 테스트 역할도 한다.
- **`REALTIME` 구간의 거래**: 거래 수는 rate(`tps`)가 정한다. 거래마다 사용자를 **균등 무작위**로 고르고, 금액은 그 사용자의 페르소나 분포(§3.1)에서 뽑는다. 페르소나의 하루 λ는 따라잡기 구간에서만 쓴다. λ대로 두면 1만 명 × 약 0.7건/일 ≈ 0.08 tps라 실시간 부하 · 지연 측정이 되지 않는다. 같은 사용자 순서 규칙(§2.5)은 그대로 지키고, `DRIFT` 대상은 4주차 배수를 유지한다. 계획 주입은 없고 즉석 주입(§5.1)만 받는다. 이 구간은 재현 대상이 아니므로(§2.3) 사용자 선택 난수는 따라잡기 구간의 사용자별 난수와 섞지 않는다.

### 2.3 재현성
- 봇 입력은 `seed`와 `T0`다. 같은 seed면 따라잡기 구간의 거래열은 **`T0`만큼 평행 이동한 것과 같다**(상대 시각이 같다).
- FDS의 판정은 상대 시각(`approvedAt − W`, `spanDays`, cooldown)에만 기대므로, 따라잡기 구간의 판정과 품질 리포트는 실행마다 같다.
- `REALTIME` 구간은 벽시계에 묶여 있어 재현 대상이 아니다. **품질 리포트의 기준 구간은 `CATCH_UP`이다.**
- 시나리오 실행(§5.6)은 userId에 실행마다 다른 `runKey`가 들어간다. 같은 seed면 거래열은 userId의 `runKey`만 다르다. 난수는 사용자 번호로 파생하고 **`runKey`로 파생하지 않는다.**

### 2.4 fake-pg 계약
- 결제 요청에 선택 필드 `simulatedApprovedAt`을 둔다. 있으면 fake-pg는 그 값을 `approvedAt`으로 쓰고, 없으면 자기 시계를 쓴다. 봇은 `CATCH_UP` 구간에서만 이 필드를 보낸다.
- fake-pg는 `simulatedApprovedAt`이 벽시계보다 미래면 요청을 거부한다.
- 결제 요청 전체 계약(멱등 키, 응답 순서)은 §6.1에 있다.
- 이 필드는 fake-pg의 HTTP 요청에만 있다. Kafka 페이로드(`TransactionAuthorizedV1`)는 바뀌지 않는다. FDS는 `approvedAt`이 시뮬레이션 값인지 알 수 없다.

### 2.5 지켜야 할 것 (FDS 바깥 · 인프라)
| 항목 | 규칙 | 이유 |
|---|---|---|
| Kafka 레코드 timestamp | **발행 시각(기본 CreateTime)을 그대로 둔다.** `ProducerRecord`에 `approvedAt`을 timestamp로 넣지 않는다 | 토픽 보존 기간이 7일이라, timestamp가 90일 전이면 들어오자마자 삭제 대상이 된다 |
| 사용자별 순서 | 가상 시계 하나로 전체 사용자를 진행하고, 시각 순서대로 발행한다. 결제 요청은 여러 개를 동시에 보내되 **같은 사용자의 다음 결제는 앞 결제의 응답을 받은 뒤에** 보낸다 | 키가 `userId`라 같은 사용자의 거래는 같은 파티션에 시각 순서로 쌓인다. 순서가 뒤집히면 baseline이 달라진다 |
| evaluation 파티션 | 따라잡기를 시작하기 전에 `T0 − 90일 − 여유(1개월)`부터 월 파티션을 미리 만든다. **DEFAULT 파티션은 두지 않는다** | DEFAULT에 행이 쌓이면 그 범위의 파티션을 나중에 만들 수 없다 |
| 정답 발행 | `NORMAL`을 포함한 **모든 거래**의 정답을 `runId`·`phase`와 함께 발행한다 (§7.3) | 리포트가 실행·구간별로 나누고, 오탐률을 낸다 |

### 2.6 FDS 쪽에 생기는 효과 (코드 변경 없음)
| 항목 | 따라잡기 구간에서 | 대응 |
|---|---|---|
| 지연 도착 판정 (`now − approvedAt > 24h`, F001 §5.5) | 거의 모든 거래가 걸린다 | 이 규칙은 metric만 남기고 판정은 그대로다. 정합성 영향 없음. 리포트에서 구간별로 나눠 본다 |
| 평가 지연 목표 (F001 §10, p99 < 500ms) | `detectedAt − approvedAt`이 수십 일로 나온다 | 지연 목표는 `REALTIME` 구간에서만 잰다. 구간 경계는 봇이 리포트에 넘긴다 |
| cooldown 병합 (F001 §6.3) | `approvedAt` 기준이라 가상 시각대로 정상 동작 | - |
| Redis TTL · `processed` 정리 | 벽시계 기준이라 영향 없음 | - |
| 운영자 레이블 | 따라잡기 구간 알림에는 레이블이 달리지 않는다. pending이 쌓인다 | 의도된 동작. 자동 승격은 M5 |

### 2.7 설정 (봇, `application.yml`)
| 키 | 기본값 | 뜻 |
|---|---|---|
| `sim.seed` | (필수) | 난수 seed |
| `sim.clock.catch-up-days` | `90` | 따라잡기 길이 (F001 `W`와 같게 유지) |
| `sim.clock.catch-up-tps` | `500` | 따라잡기 구간 처리량 상한 |
| `sim.user-count` · `sim.new-user-percent` | `10000` · `5` | 사용자 수, 따라잡기 중간 신규 가입 비율 (§3.1) |
| `sim.realtime-tps` | `5` | 실시간 구간 기본 rate (§5.1 `PATCH /rate`로 바꾼다) |
| `sim.scenarios.*` | §4.1 기본 수량 | 시나리오 주입 수량 |
| `sim.eligibility.*` | `10` / `7` / `90` | 봇이 자기 승인 이력으로 판단하는 자격(`n`, `spanDays`, `W`). F001 §5.2와 같게 둔다 |
| `sim.concurrency` | `32` | 결제 동시 전송 작업자 수. 사용자는 작업자 하나에만 붙는다 (§2.5) |
| `sim.fake-pg.*` · `sim.retry.*` | | fake-pg 주소(env `FAKEPG_BASE_URL`)·timeout, 재시도 횟수·백오프 |
| `sim.kafka.*` | | env `KAFKA_BOOTSTRAP_SERVERS`, `acks=all`, idempotence |

### 2.8 기각한 대안
- **실시간으로만 기다리기**: 리포트 한 번에 몇 주가 걸리고 seed 재현이 사실상 안 된다.
- **개발 환경에서 자격 임계값 낮추기**: 운영과 다른 룰을 측정하게 되고, 콜드스타트 경로(R-AMT-003)를 검증할 수 없다.
- **프로필 직접 주입**: 봇이 detection 소유 데이터에 쓰게 되어 ADR-0005 위반이고, 실제 처리 경로를 거치지 않는다.
- **계속 가속하는 시계**: `approvedAt`이 미래가 되어 지연 지표가 음수가 되고 미래 파티션이 필요해진다.

## 3. 페르소나와 금액 분포

### 3.1 페르소나
| 페르소나 (`Persona`) | 금액 분포 (log-normal, 중앙값 / σ) | 빈도 (하루 Poisson λ) | 목적 |
|---|---|---|---|
| `STUDENT` | 8,000원 / 0.6 | 1.0 | 소액 위주. FLOOR(30만 원)가 소액 오탐을 막는지 |
| `OFFICE_WORKER` | 25,000원 / 0.7 | 0.7 | F001 §5.4 계산 예시와 같은 분포 |
| `HIGH_SPENDER` | 150,000원 / 0.9 | 0.5 | `LEGIT_BIG_PURCHASE` 오탐 측정 |
| `SUBSCRIBER` | 고정 금액 2~3종 (σ ≈ 0) | 주 1~2건 | 금액이 같아 MAD = 0인 경우, `MAD_EPS` 하한 검증 |

- 기본 비율 `30 / 40 / 15 / 15`, 사용자 1만 명. 금액은 **100원 단위로 반올림**하고 최소 100원이다.
- 사용자 등장: 95%는 `T0 − 90일`부터 있다. **5%는 따라잡기 구간 중간에 "신규 가입"으로 등장**한다 (`COLD_LARGE` 대상).
- `userId`·`merchantId` 형식은 naming §10을 따른다. 가맹점·MCC는 페르소나별 가중치로 뽑는다 (탐지에는 쓰지 않는다).
- 국가는 `KR`로 고정한다. 채널(`ONLINE`/`OFFLINE`)은 페르소나별 `ONLINE` 비율로 뽑는다: `STUDENT` 70% · `OFFICE_WORKER` 50% · `HIGH_SPENDER` 40% · `SUBSCRIBER` 100%. 카드는 사용자당 하나(`****-****-****-<4자리>`)를 사용자 난수로 만든다. 셋 다 탐지에 쓰지 않으므로 실행 명세에 싣지 않는다.

### 3.2 파라미터 위치
- 기본값은 봇 `application.yml`(`sim.personas.<name>.median-krw` / `sigma` / `daily-rate`, `sim.persona-mix`)에 둔다.
- 실행 시작 요청(§5)에서 덮어쓸 수 있다. 덮어쓴 값을 포함한 **최종 값 전체를 실행 명세(§5.3)에 남긴다.**

## 4. 시나리오 주입과 정답 발행

### 4.1 계획 주입
실행을 시작할 때 seed로 **주입 계획**(어떤 사용자에게 어떤 가상 시각에 어떤 시나리오)을 먼저 만들고, 그 계획대로 거래를 만든다. 확률 주입은 쓰지 않는다 (시나리오별 표본 수가 흔들려 recall 신뢰구간이 불안정하다).

| 시나리오 | 기본 수량 | 대상 | 규칙 |
|---|---|---|---|
| `SPIKE_10X` | 300건 | `STUDENT`·`OFFICE_WORKER` | **그 사용자가 자격(`n ≥ 10`, `spanDays ≥ 7`)을 갖춘 뒤에만** 넣는다. 금액은 봇이 아는 그 사용자의 최근 90일 최대치 × 8~15 |
| `DRIFT` | 100명 | 전용 집단 | 4주 동안 매주 금액 중앙값 +10% |
| `COLD_LARGE` | 100명 | 신규 가입 집단 | 가입 직후(첫 5건 안) 100만 원 이상 1건 |
| `LEGIT_BIG_PURCHASE` | 200건 | `HIGH_SPENDER` | 100만 원 전후 1건 |
| `NORMAL` | 나머지 전부 | 전원 | 페르소나 분포대로 |

- 수량은 실행 시작 요청에서 바꿀 수 있고, 실행 명세에 남는다. 수량이 대상 집단보다 크면 실행 시작을 거부한다(400). 조용히 줄이면 명세와 실제가 어긋난다.
- **`SPIKE_10X` · `LEGIT_BIG_PURCHASE` · `COLD_LARGE`는 계획된 시각에 거래를 하나 더 만든다.** 기존 거래를 바꾸는 방식은 계획 시각 뒤에 그 사용자 거래가 없으면 주입이 사라진다.
  - `SPIKE_10X`는 따라잡기 21일째부터 끝나기 2일 전 사이에 계획한다. 계획 시각에 자격이 없으면 자격을 갖춘 다음 거래 때 넣는다. 거절·실패하면 다시 넣는다.
  - `COLD_LARGE`는 가입 후 3일 안에 넣되, 그보다 먼저 5번째 거래가 오면 그 거래를 대신한다.
- `SPIKE_10X` 금액에는 하한을 두지 않는다. `STUDENT`는 최대치가 약 2.5만 원이라 spike 상당수가 F001 `FLOOR`(30만 원) 아래로 떨어지고, 정답은 그대로 `expectedAnomaly = true`라 FN으로 잡힌다. 리포트는 이 몫을 FLOOR가 놓치는 소액 급증으로 읽는다. 짧은 시간에 여러 번 나눠 결제하는 패턴은 건별 금액 룰의 범위가 아니고 F002(velocity) 시나리오로 다룬다 (F001 §1.2).
- `SPIKE_10X`·`COLD_LARGE` 거래는 **봇의 자격·최대치 계산 이력에서 뺀다** (FDS가 PENDING으로 baseline에서 빼는 것과 같다). 넣으면 다음 spike가 부풀려진 최대치로 계산된다.
- `DRIFT`는 시작 후 1~4주차에 금액을 ×1.1, ×1.21, ×1.331, ×1.4641로 올린다. 4주가 끝난 뒤에는 4주차 수준을 유지하고 `NORMAL`로 표시한다. 시작 시각은 따라잡기 14일째부터 끝나기 28일 전 사이에 뽑는다.
- **대상 배정**: 한 사용자에게는 시나리오를 **하나만** 배정한다 (비복원 추출). 시나리오끼리 원인이 섞이면 리포트에서 FN · FP를 한 시나리오로 돌릴 수 없다.
  - 사용자 집단(`UserCohort`)은 `REGULAR`(처음부터 있음) · `NEW_JOINER`(따라잡기 중간 가입) · `DRIFT`다. `COLD_LARGE`는 `NEW_JOINER`에서, 나머지 시나리오는 `REGULAR`에서만 뽑는다.
  - `DRIFT` 집단은 `OFFICE_WORKER` `REGULAR` 사용자에서 먼저 뽑고, `SPIKE_10X`는 남은 `STUDENT` · `OFFICE_WORKER` `REGULAR`에서 뽑는다. 수량 검증(400)도 이 차감 뒤의 집단 크기로 한다.
  - 계획 단계는 `Scenario.entries` 순서로 돈다. 요청 본문 맵의 순서대로 돌면 같은 seed에서도 난수 소비 순서가 바뀐다.
- `LEGIT_BIG_PURCHASE` 금액: log-normal 중앙값 1,000,000원 · σ 0.15 (대략 75만~135만 원), 100원 단위. `SPIKE_10X`의 8~15배처럼 이 문서에 고정하고 설정으로 빼지 않는다.
- 시나리오 목록과 기대 결과는 F001 §9가 정본이다. 여기서는 주입 방법만 정한다.

### 4.2 정답 발행 시점
- 결제 요청의 `Idempotency-Key`는 `(seed, runId, 사용자, 사용자 내 순번)`에서 결정적으로 만든다. `runId`를 섞지 않으면 같은 seed의 두 번째 실행이 fake-pg 원장에서 첫 실행의 `PUBLISHED`를 만나 이벤트 없이 옛 `txnId`를 돌려받는다. 키는 FDS가 보지 않으므로 재현성(§2.3)에 영향이 없다.
- `txnId`는 fake-pg가 만들므로, 봇은 **승인 응답(200)을 받은 뒤** `sim.ground-truth.recorded.v1`을 발행한다. 거절·실패한 결제는 정답도 없다.
- 봇이 승인과 정답 발행 사이에 죽으면 "정답 없는 알림"이 생길 수 있다. 품질 리포트는 이를 **`UNKNOWN`** 으로 따로 센다.
- 기각: 봇이 요청 ID를 만들어 FDS 이벤트에 싣는 방식. 시뮬레이션 사정으로 FDS 계약(`TransactionAuthorizedV1`)을 바꾸게 된다.

## 5. 제어 API와 실행 명세

### 5.1 traffic-bot 제어 API (19322)
| 메서드 · 경로 | 내용 |
|---|---|
| `POST /api/sim/runs` | 실행 시작. 본문 = 실행 명세 초안(seed, 사용자 수, 페르소나 비율·파라미터, 시나리오 수량, `catchUpTps`). `runId`(UUIDv7)를 돌려준다 |
| `GET /api/sim/runs/{runId}` | 상태, 현재 구간(`CATCH_UP`/`REALTIME`), 진행 카운터, 실행 명세 |
| `PATCH /api/sim/runs/{runId}/rate` | 실시간 구간 rate 변경 |
| `POST /api/sim/runs/{runId}/injections` | 실시간 구간 즉석 주입 (데모용). 정답도 발행한다 |
| `POST /api/sim/runs/{runId}/stop` | 정지 |
| `GET /api/sim/runs/current` | 지금 메모리에 있는 실행(도는 중이거나 마지막에 끝난 것) 하나. 없으면 404. 봇 제어 화면이 화면을 다시 띄울 때 `runId` 없이 다시 읽는 용도다 (§5.4) |
| `POST /api/sim/payments` | **연결 확인 결제**(§5.5 `/pay`). 본문 `{"amount": 10000, "idempotencyKey": "<UUID, 선택>"}`. 고정 사용자로 fake-pg 승인 1건을 보내고 `{"data":{"idempotencyKey","txnId","approvedAt"}}`를 돌려준다. Discord `/pay`와 같은 UseCase를 부른다. 시나리오 실행(§5.6)이 생기면 지운다 |
| `POST /api/sim/echo` | 연결 확인용. 본문 `{"message": "..."}`을 `ApiResponse` 봉투(`{"data":{"message":…}}`)로 그대로 돌려준다. Discord `/echo`와 같은 UseCase를 부른다 |
| `POST /api/sim/carry` | traffic-bot → fake-pg 연결 확인용. 본문 `{"message": "..."}`. 봇이 fake-pg `POST /v1/echo`(§6.3)로 보냈다가 `{"data":{"message","trafficBotReceivedAt","trafficBotTraceId","fakePgReceivedAt","fakePgTraceId"}}`로 돌려준다. Discord `/carry`와 같은 UseCase다. `trafficBotTraceId`는 WebAdapter가 자기 span에서 읽는다. fake-pg에 닿지 못하면 503 `FAKE_PG_UNAVAILABLE` |

- **필드 이름.** 콘솔(`frontend/`, §5.4)이 아래 이름을 쓴다. 봇 제어 API와 콘솔의 `api/` · `model/`을 같은 PR에서 맞춘다.

| 경로 | 필드 |
|---|---|
| `POST /api/sim/runs` 요청 | `seed` · `userCount` · `catchUpTps` · `stopAfterCatchUp` · `scenarioQuantities`(시나리오 이름 → 수량) |
| `PATCH …/rate` 요청 | `rate` |
| `POST …/injections` 요청 | `scenario` |
| 실행 응답 (`GET …/runs/current`) | `runId` · `status` · `phase` |
| 2xx가 아닌 응답 | 화면에 보일 문구를 `message`나 `error`에 담는다. 없으면 dashboard가 상태 코드만 보여 준다 |

- 실행 시작 요청에 `stopAfterCatchUp`(기본 false)을 줄 수 있다. 켜면 따라잡기가 끝나는 순간 실행을 `COMPLETED`로 끝낸다 (품질 실행용). 실시간 구간에 영향만 주는 값이라 실행 명세에는 싣지 않는다.
- **동시에 실행은 하나만** 허용한다. 실행 상태는 메모리에만 둔다. 봇이 재시작하면 같은 seed로 다시 돌린다.
- **재현성 규칙**: 따라잡기 구간의 명세는 시작 시 고정한다. rate 변경과 즉석 주입은 `REALTIME`에서만 받는다 (`CATCH_UP` 중이면 409).
- 경로는 FDS의 `/api/<svc>/…` 규칙을 따르되 `<svc>` 자리에 `sim`을 쓴다 (FDS 바깥).
- 실행 상태(`RunStatus`)는 `RUNNING` → `COMPLETED`(`stopAfterCatchUp`) | `STOPPED`(정지 요청) | `FAILED`(아래 실패 처리)이고, 구간(`SimulationPhase`)과 따로 둔다.
- **결제 실패 처리**: fake-pg가 503을 돌려주거나 timeout이 나면 **같은 `Idempotency-Key`로** `sim.retry.*`(횟수 · 지수 백오프)만큼 다시 보낸다. 키가 같으므로 fake-pg가 결과를 하나로 묶는다 (§6.1). 재시도를 다 쓰면 그 거래를 건너뛰지 않고 **실행을 `FAILED`로 끝낸다.** 건너뛰면 실행 명세와 실제 거래열이 어긋나 같은 seed의 리포트가 달라진다. 400 · 422처럼 재시도해도 결과가 같은 응답은 봇 버그이므로 다시 보내지 않고 바로 `FAILED`로 끝낸다. `FAILED` 실행은 품질 리포트의 기준으로 쓰지 않고, 같은 seed로 다시 돌린다. 이미 승인된 거래의 정답은 그대로 발행한다.

### 5.2 접근 경로
봇은 FDS 바깥이라 gateway 뒤에 두지 않는다. 호스트에 포트를 노출하지 않는다(ADR-0008).

**콘솔은 `https://fds.gijun.net`으로 공개한다.** 봇 포트는 호스트에 열지 않는다.

```
[브라우저] ──▶ 호스트 nginx (fds.gijun.net, TLS) ──▶ 127.0.0.1:19330 콘솔 nginx ──▶ /api/sim/ ──▶ fds-traffic-bot:19322
```

- 호스트 nginx는 다른 `*.gijun.net` 사이트처럼 와일드카드 인증서(`gijun.net-0001`)로 TLS를 끝내고 통째로 넘긴다. 경로를 가르지 않는다. 설정의 정본은 `deploy/nginx/fds.gijun.net.conf`이고 사람이 적용한다.
- 콘솔 컨테이너는 `127.0.0.1:19330`에만 포트를 연다. 바깥에서 직접 닿지 않는다.
- 콘솔 nginx는 봇과 같은 Docker 네트워크(`fds-net`)에서 `/api/sim/`만 봇으로 넘기고, IP당 5r/s(burst 10)를 넘으면 429를 돌려준다.
- 봇 자체에는 인증이 없다. 공개 주소에서 누구나 `/api/sim/**`를 부를 수 있으므로, 공개된 API가 무엇을 할 수 있는지가 곧 위험의 크기다.

**미결정: 인증.** 지금 열린 API는 연결 확인(echo · carry)뿐이라 요청 수 상한만 둔다. **실행 제어 API(§5.1 `runs` · §5.6 시나리오 실행)를 콘솔에 붙이기 전에 인증을 정한다.** 누구나 시뮬레이션을 돌리면 N100 한 대에서 같이 쓰는 Kafka와 DB에 부하가 간다.
- 선택지: 호스트 nginx Basic 인증 / `lab-server` 로그인(`auth_request`) 재사용 / 콘솔 자체 로그인.
- curl로 봇을 직접 부를 때는 SSH 터널을 쓴다.

### 5.3 실행 명세 (`sim.run.started.v1`)
- 실행을 시작하면 봇이 명세를 **`sim.run.started.v1`**(key = `runId`, 파티션 1)에 발행한다. 품질 리포트는 정답·알림과 함께 이 토픽을 읽는다 (§7.2).
- 페이로드 `RunStartedV1`: `runId`, `seed`, `t0`, `catchUpDays`, `catchUpTps`, `userCount`, `newUserPercent`, `eligibility`(`minCount` · `minSpanDays` · `windowDays`), 페르소나 최종 파라미터와 비율, 시나리오 수량, `startedAt`.
- 첫 발행 전까지는 v1을 직접 고칠 수 있다. 첫 발행 뒤에는 ADR-0007대로 필드 추가만 한다. 거래열을 바꾸는 값은 모두 명세에 있어야 한다 (§3.2 "최종 값 전체").
- 기각: 봇 API에서만 조회(재시작하면 사라진다), 정답 레코드마다 명세 싣기(중복이 너무 크다).

### 5.4 콘솔 (`frontend/`)
봇을 화면에서 돌리는 화면은 **이 저장소의 콘솔(`frontend/`)이다** ([ADR-0020](../adr/0020-in-repo-console-frontend.md)). Kotlin/JS + Compose HTML이고 별도 Gradle 빌드다. **§5.1 제어 API의 클라이언트일 뿐**이라 화면에서 하는 일은 전부 curl로도 할 수 있어야 한다. 탐지 · 알림 · 품질 화면도 같은 콘솔의 메뉴로 넣는다.

```
[브라우저] 콘솔 ──▶ 같은 출처 /api/sim/** ──▶ (개발: webpack proxy · 배포: nginx) ──▶ traffic-bot 19322
[curl]    ──▶ SSH 터널 ──▶ traffic-bot 19322
```

| 항목 | 값 |
|---|---|
| 개발 서버 | `frontend/gradlew jsBrowserDevelopmentRun` (19330). `/api/sim`은 env `TRAFFIC_BOT_URL`(없으면 `http://localhost:19322`)로 넘긴다 |
| 배포 | `deploy/docker-compose.yml`의 `console`(`frontend/Dockerfile`, nginx, `mem_limit` 64m, `fds-net`, `127.0.0.1:19330`). `/api/sim/`을 `fds-traffic-bot:19322`로 넘긴다. Jenkins 잡의 `SERVICE=console`로 따로 올릴 수 있다. 공개 주소는 `https://fds.gijun.net`이다 (§5.2) |
| 구조 | `nav/Menu`(메뉴 그룹 · 경로 · 상태) → `ui/Layout`(사이드바 · 헤더 · 푸터) → `page/*`. API 호출은 `api/`, 응답 모델은 `model/` |
| 메뉴 | 메뉴 하나가 경로 하나다. API가 아직 없는 화면은 `PLANNED`로 두고 마일스톤 · 근거 문서를 보여 주는 자리 화면이 뜬다. API가 생기면 같은 경로에서 연다 |
| 디자인 시스템 | `styles.css`의 CSS 변수(색 · 글자 · 간격 · 라이트/다크)와 `ui/Parts`의 컴포넌트. 목록은 `/system/design` 화면이다. 화면은 이것만으로 만든다 |

| 화면 | 경로 | 부르는 API |
|---|---|---|
| 연결 확인 (탭: Echo · Carry) | `/sim/connection` | `POST /api/sim/echo` · `POST /api/sim/carry` |
| 실행 현황 (3초마다 다시 읽는다) | `/sim/runs` | `GET /api/sim/runs/current` (404면 "실행 없음") |
| 시나리오 실행 · 연결 확인 결제 | `/sim/scenarios` · `/sim/payments` | §5.6 · `POST /api/sim/payments` (자리 화면) |

아래는 실행 제어가 열렸을 때 화면 요소와 API의 대응이다.

| 화면 요소 | 부르는 API |
|---|---|
| 실행 시작 폼: seed, 사용자 수, 페르소나 비율, 시나리오 수량, `catchUpTps`, `stopAfterCatchUp` | `POST /api/sim/runs` |
| 상태 패널: 상태, 구간(`CATCH_UP`/`REALTIME`), 진행 카운터, 실행 명세. 몇 초마다 새로 읽는다 | `GET /api/sim/runs/{runId}` |
| 화면을 처음 띄울 때 지금 실행 찾기 | `GET /api/sim/runs/current` |
| rate 슬라이더 (`REALTIME`에서만 켠다) | `PATCH /api/sim/runs/{runId}/rate` |
| 즉석 주입 버튼 `SPIKE_10X` · `LEGIT_BIG_PURCHASE` (`REALTIME`에서만 켠다) | `POST /api/sim/runs/{runId}/injections` |
| 정지 버튼 | `POST /api/sim/runs/{runId}/stop` |

- 화면은 상태를 갖지 않는다. 실행 상태의 정본은 봇이고, 화면은 화면을 다시 띄우면 봇에서 다시 읽는다.
- `CATCH_UP` 중 rate 변경·주입은 봇이 409로 거절한다 (§5.1 재현성 규칙). 화면은 버튼을 꺼 둘 뿐이고 규칙을 따로 판단하지 않는다.
- 봇에 CORS를 열지 않는다. 화면은 같은 출처의 `/api/sim/**`만 부르고 개발 서버 proxy · nginx가 봇으로 넘긴다.
- 화면은 Kafka나 fake-pg에 직접 붙지 않는다.

### 5.5 채팅 제어 클라이언트 (Discord · Slack)
봇 제어의 **첫 클라이언트는 Discord**다. 봇 제어 화면(§5.4)은 그다음에 붙인다.
Discord도 봇 제어 화면과 같은 위치다: **§5.1 제어 API의 클라이언트일 뿐**이라 Discord로 할 수 있는 일은 전부 curl로도 할 수 있다.

- **입력 경로는 봇 제어 화면 · Discord · Slack 셋이다** (`ControlClient`). Slack도 이 절의 규칙을 그대로 따르고, 어댑터는 `infrastructure/adapter/inbound/slack`이다. 세 경로는 같은 UseCase를 부르고, 경로끼리 동시에 들어온 명령의 순서는 봇 application이 정한다 (§5.6 대기열).
- 채팅 명령은 §5.6의 `run` · `status` · `cancel`이다. 제어 API에 없는 동작을 만들지 않는다. 예외는 아래 연결 확인용 명령 셋이다.
  - `/echo <message>`: 연결 확인용. 입력을 그대로 돌려주고 멘션은 울리지 않는다. 명령은 env `DISCORD_GUILD_ID` 서버에만 길드 명령으로 등록한다.
  - `/carry <message>`: **traffic-bot → fake-pg 연결 확인용**. 봇이 메시지를 fake-pg `POST /v1/echo`(§6.3)로 보내고, 두 앱이 각자 받은 시각을 붙여 돌려준다. Discord가 fake-pg에 직접 붙는 것이 아니라 봇 application이 outbound client 포트로 부른다.
    - 응답 형식(멘션은 울리지 않는다). 시각은 UTC ISO-8601(`Instant.toString()`):
      ```
      <message>
      traffic-bot : <trafficBotReceivedAt> traceId=<trafficBotTraceId>
      fake-pg : <fakePgReceivedAt> traceId=<fakePgTraceId>
      ```
    - `trafficBotReceivedAt`은 봇 handler가 명령을 받은 시각, `fakePgReceivedAt`은 fake-pg handler가 요청을 받은 시각이다. 둘 다 주입한 `Clock`으로 잰다. 줄 형식은 Discord 어댑터가 결과 DTO에서 만든다.
    - `traceId`는 각 앱이 **자기 현재 span의 traceId**를 읽어 싣는다 (Micrometer Tracing, ADR-0018). 두 값이 같으면 `traceparent` 전파가 동작한 것이고, 다르면 끊긴 것이다. 봇의 trace는 Discord 어댑터가 연 observation에서 시작한다. 현재 traceId를 읽는 일은 adapter만 한다: fake-pg는 WebAdapter가 응답 DTO에 넣고(커맨드 · 결과에는 없다), 봇은 Discord 어댑터가 응답을 만들 때 자기 traceId를 읽는다. fake-pg의 traceId는 응답 본문의 값이라 봇 application에는 client 포트 결과의 문자열로만 지나간다. application · domain은 tracing API를 모른다. trace가 없으면 `-`로 표시한다.
    - fake-pg가 꺼져 있거나 timeout(`sim.fake-pg.*`)이 나면 실패 메시지로 답한다. "생각 중…"에서 멈추게 두지 않는다.
    - 명령 등록: `updateCommands()`는 서버의 명령 목록을 통째로 바꾸므로 `/echo` · `/carry` · `/pay`의 `CommandData`를 한 번에 넘긴다.
    - 구조: Discord 어댑터는 `SlashCommandAdapter`를 구현하고 `DiscordConfig`가 전부 모아 등록한다. `CarryDiscordAdapter`가 observation `sim.discord.command`(`command=carry`)를 열고, `TraceIds.coroutineContextOf(observation)`(MDC용 `PropagationContextElement` + WebClient용 `ReactorContext`) 안에서 로그를 찍으며 `CarryMessageUseCase` → `EchoQueryClientPort` → `@HttpExchange` `FakePgHttpClient`(Boot `WebClient.Builder`, connect 1000ms · response 3000ms)로 부른다. 그래서 WebClient span이 그 자식이 되고 `traceparent`가 붙는다. 메시지 옵션 상한은 1800자다(응답 두 줄을 붙여도 Discord 2000자 안에 든다).
  - `/pay <amount> [key]`: **연결 확인 결제**(`SmokePayment`, naming §1). 봇이 fake-pg `POST /v1/payments`(§6.1)로 승인 1건을 보내고 결과를 돌려준다. 제어 API `POST /api/sim/payments`(§5.1)와 같은 UseCase다.
    - `amount`는 정수 옵션(1 이상, Discord가 타입을 검증한다). `key`는 선택 문자열이고, 주면 그 `Idempotency-Key`로 보낸다(같은 키 재요청이 같은 `txnId`를 돌려주는지 볼 때 쓴다). 없으면 봇이 UUID를 만든다.
    - 사용자는 고정 `u_smoke_000001`이다(시뮬레이션 사용자 `u_<6자리>` · `u_<runKey>_<6자리>`와 겹치지 않는다). `merchantId` · `mcc` · `channel` · `country` · `cardMasked`는 봇 설정 `sim.smoke-payment.*`의 고정값이고 `simulatedApprovedAt`은 보내지 않는다.
    - **정답 · 실행 명세를 발행하지 않는다.** 시나리오가 아니다. 재시도도 하지 않는다(실패를 그대로 보여 주는 것이 목적이다).
    - 응답 형식: 승인이면 `idempotencyKey` · `txnId` · `approvedAt` 세 줄, 거절(400 · 422)이면 코드와 메시지, 사용 불가(503 · timeout)면 실패 메시지. 구조는 `/carry`와 같다(`PayDiscordAdapter`가 observation `sim.discord.command`(`command=pay`)를 연다).
    - 시나리오 실행(§5.6 `run`)이 생기면 `/pay`와 `POST /api/sim/payments`를 지운다.
- 어댑터는 명령을 커맨드로 바꿔 UseCase를 부르는 일만 한다. `CATCH_UP` 중 rate 변경 · 주입 거절(409에 해당) 같은 규칙은 봇 application이 정하고, Discord는 결과를 메시지로 돌려줄 뿐이다.
- Discord 연결은 봇이 Discord로 여는 바깥 방향 연결이라, 호스트 포트 노출 금지(§5.2)와 충돌하지 않는다.
- 봇 토큰은 env(`DISCORD_BOT_TOKEN`)로만 받는다. 기본값을 두지 않고, 토큰을 로그에 남기지 않는다. 명령을 받을 서버는 env로 제한한다(채널 제한은 미결). Slack 토큰도 같은 규칙이다 (env 이름은 연결 방식과 함께 정한다, §5.6 미결).
- Discord는 Kafka나 fake-pg에 직접 붙지 않는다.

| 결정 | 내용 · 기각한 대안 |
|---|---|
| 어댑터 위치 | **traffic-bot의 inbound adapter `infrastructure/adapter/inbound/discord`**. JVM이 늘지 않고 웹 어댑터와 같은 UseCase를 부른다. 기각: 별도 앱이 §5.1 HTTP를 부른다 (프로세스 · 메모리가 하나 더 든다) |
| 라이브러리 | **JDA**. 가장 널리 쓰이고 자료가 많다. 기각: Kord(코루틴 친화적이지만 생태계가 작다), Discord4J(Reactor 기반) |
| 명령 형식 | **슬래시 명령**. 인자 타입을 Discord가 검증한다. 기각: 접두어 텍스트 명령(파싱을 직접 해야 한다) |

이상 알림을 Discord로 받는 것은 이 절과 다른 일이다. 그것은 alert-service의 알림 adapter이고 F001 §미결 #1을 따른다.

### 5.6 시나리오 실행과 대기열
제어 클라이언트(봇 제어 화면 · Discord · Slack)는 **"시나리오 X를 돌려라"** 명령을 보낸다.

| 명령 | 동작 |
|---|---|
| `run <시나리오>` | 시나리오 실행 요청(`RunRequest`)을 대기열에 넣고 요청 ID와 순번을 돌려준다 |
| `status` | 지금 실행과 대기열 |
| `cancel <요청 ID>` | 대기 중이면 대기열에서 뺀다. 실행 중이면 `STOPPED`로 멈춘다 |

**명령 하나 = 실행 하나**
- 봇이 프리셋 명세로 실행을 시작한다. 시나리오 수량은 고른 시나리오만 넣고 나머지는 0이다. `NORMAL`을 고르면 이상 시나리오가 없는 실행이다 (오탐 측정용). 실행 · 주입 계획 · 정답 발행은 §4 · §5.1 · §5.3 그대로다.
- seed · 사용자 수 · 페르소나 · 시나리오 수량 기본값은 봇 설정 `sim.scenario-run.*`에서 application이 채운다. **adapter에 기본값을 두지 않는다** (경로마다 명세가 달라진다). seed를 주지 않으면 봇이 만들고 실행 명세(§5.3)에 남긴다.
- **따라잡기가 끝나면 실행을 끝낸다** (`stopAfterCatchUp` 고정). `REALTIME`으로 넘어가면 실행이 끝나지 않아 대기열이 멈춘다.
- 기본 사용자 수는 1천 명이다. 1만 명이면 약 60만 건 · 20분(§2.2)이라 대기열 한 칸으로 길다. 1천 명이면 약 6만 건 · 2분이다.
  - 시나리오 수량도 사용자 수에 맞춰 `sim.scenario-run.*`에 둔다. 1천 명이면 `HIGH_SPENDER` 약 150명 · 신규 가입 약 50명이라, §4.1 기본 수량(`LEGIT_BIG_PURCHASE` 200 · `COLD_LARGE` 100)이면 400으로 거부된다.

**대기열 (거절 대신 대기)**
- 동시에 도는 실행은 여전히 하나다 (§5.1). 실행 중에 온 요청은 메모리 FIFO 대기열(`RunQueue`)에 쌓이고, 앞 실행이 끝나면(`COMPLETED` · `STOPPED` · `FAILED`) 다음 요청을 꺼내 시작한다.
- 넣기 · 꺼내기 · 취소는 **핸들러 한 곳에서 원자적으로** 한다. adapter가 "지금 실행 중인가"를 먼저 묻고 넣지 않는다. 경로가 셋이라 그 사이에 다른 경로의 요청이 끼어든다.
- 상한은 `sim.queue.capacity`다. 넘치면 `Conflict`(409)로 거절한다.
- 대기열은 메모리에만 둔다. 봇이 재시작하면 사라진다 (실행 상태와 같은 규칙, §5.1).
- 커맨드는 요청자 `requestedBy`(`ControlClient` + 그 클라이언트의 사용자 ID)를 싣는다. 로그 · MDC에만 남기고 실행 명세 · 정답 계약에는 싣지 않는다.

**실행 간 격리: 실행마다 userId를 나눈다**
- 대기열로 실행이 연달아 돌면 같은 userId를 다시 써서, 다음 실행의 따라잡기 거래가 앞 실행이 쌓은 지출 프로필 위에 들어간다 (§7.5). 홈서버에서는 실행마다 `down -v`를 할 수 없다.
- 그래서 시나리오 실행의 userId는 **`u_<runKey>_<6자리>`** 다 (naming §10). `runKey`는 **runId(UUIDv7) 끝 8자**다.
  - 앞 8자는 ms 시각의 상위 비트라 약 65초 동안 같다. 취소 직후 다시 실행하면 겹친다.
  - seed에서 파생하면 같은 seed로 다시 돌릴 때 겹친다.
- FDS는 userId를 불투명 문자열로 다루므로(naming §10) FDS 코드는 바뀌지 않는다. detection에게는 실행마다 다른 사람이다.
- 기각: 실행 표시를 txnId 같은 다른 필드에 싣는다. detection은 프로필을 userId로만 묶으므로(ADR-0005) 오염은 판정 단계에서 이미 생기고, 리포트에서 `runId`로 걸러도 판정 자체가 틀려 있다. detection이 그 표시를 보고 프로필을 나누게 하면 FDS에 시뮬레이션 전용 분기가 생긴다.
- 비용: 공유 Redis에 실행당 약 20MB(1천 명, §7.5의 1만 명당 약 200MB 기준)가 TTL 100일 동안 쌓인다.

**미결**
| 항목 | 제안 · 선택지 |
|---|---|
| Slack 연결 방식 · 라이브러리 · 붙이는 시점 | 제안: Bolt for Java Socket Mode (바깥 방향 연결이라 §5.2와 맞다). Discord와 함께 / Discord 다음 |
| 실행 완료 · 실패 알림 | 제안: 요청을 보낸 채널에 보낸다 (outbound 포트 하나에 Discord · Slack 구현). 봇 제어 화면은 다시 읽는다 |
| §5.1 전체 명세 실행 · rate · 즉석 주입 · `REALTIME` 구간과의 관계 | 시나리오 실행만 남긴다 / 품질 실행용으로 둘 다 둔다. 정해지면 §5.1 · §5.4 화면 표를 고친다 |
| 채팅 adapter의 3초 응답 제한 | 제안: 먼저 ack(`deferReply` · `ctx.ack()`)하고 adapter가 소유한 `CoroutineScope`에서 UseCase를 부른 뒤 응답을 고친다. JDA · Bolt 이벤트 스레드에서 `runBlocking`하지 않는다 |
| 시나리오 실행 HTTP 경로 (봇 제어 화면 · curl) | §5.1 관계와 함께 정한다 |

## 6. fake-pg

### 6.1 결제 API와 승인–발행 정합성
`POST /v1/payments` (실제 PG를 흉내 내므로 FDS 경로 규칙을 따르지 않는다). 헤더 `Idempotency-Key`(봇이 만든 UUID) 필수 — 없거나 정식 36자 UUID가 아니면 400 `INVALID_PAYMENT_REQUEST` (`UUID.fromString`은 `1-2-3-4-5` 같은 짧은 값도 받아 주므로 길이를 먼저 본다), 본문은 `userId`, `merchantId`, `mcc`, `amount`, `currency`, `channel`, `country`, `cardMasked`, 선택 `simulatedApprovedAt`(§2.4).

**이벤트 발행 ack를 받은 뒤에 200을 돌려준다.** "이벤트가 나갔다 ⇔ 승인 응답을 받았다 ⇔ 정답이 발행됐다"가 성립해서 리포트가 왜곡되지 않는다. outbox는 바깥 시스템 흉내로는 과해서 쓰지 않는다.

결제 기록은 **원장(append-only)** 이다. 행을 UPDATE·DELETE하지 않고, 상태가 바뀔 때마다 기록을 한 줄 추가한다. 같은 `Idempotency-Key`의 현재 상태는 그 키의 기록들로 판단한다.

| 기록(`entry_type`) | 뜻 |
|---|---|
| `AUTHORIZED` | 승인 판정, `txnId` 발급. 아직 발행 ack를 받지 못했다 |
| `DECLINED` | 거절 판정. 이벤트 없음. 스키마에만 있고 쓰지 않는다 (§6.2) |
| `PUBLISHED` | 발행 ack를 받았다 |

| 단계 | 동작 |
|---|---|
| 1 | `Idempotency-Key`로 원장 조회. 기록이 있는데 요청의 `userId`·금액·통화가 기록과 다르면 422 `IDEMPOTENCY_KEY_MISMATCH` (아래). `PUBLISHED`가 있으면 그 `txnId`로 200 (재발행 없음) |
| 2 | 판정 기록이 없으면 승인한다. 거절 규칙은 없다 (§6.2) |
| 3 | 승인이면 새 `txnId`(`pg_<ULID>`)와 `approvedAt`으로 `AUTHORIZED`를 추가. 이미 `AUTHORIZED`만 있으면(이전 시도가 발행 중 실패) **그 기록의 `txnId`·`approvedAt`을 재사용** |
| 4 | `payment.transaction.authorized.v1` 발행, ack 대기. 실패하면 503 `PG_UNAVAILABLE` (`AUTHORIZED`만 남아 재시도 때 3에서 재사용) |
| 5 | `PUBLISHED`를 추가하고 200 |

**구현 규칙**
- **발행 ack를 기다리는 동안 DB 트랜잭션을 열어 두지 않는다.** 1(조회)·3(추가)·5(추가)는 각각 짧은 트랜잭션이고 4는 트랜잭션 밖이다. ack 대기(최대 `delivery-timeout-ms`)가 커넥션을 붙잡으면 동시 요청 몇 개로 풀이 바닥난다.
- UNIQUE 경합(추가가 0행)으로 1단계부터 다시 읽는 재시도는 **최대 3회**다(첫 조회를 합쳐 최대 4회). 넘으면 503 `PG_UNAVAILABLE`.
- **같은 키 요청은 fake-pg 안에서 줄을 세운다.** 1~5단계를 키 단위 코루틴 `Mutex` 안에서 진행한다(§8.1). 원장만으로는 "이전 시도가 발행 중 실패한 `AUTHORIZED`"와 "다른 요청이 지금 발행 중인 `AUTHORIZED`"를 구분하지 못한다. 줄을 세우지 않으면 병렬 요청들이 다시 읽은 뒤 각자 `RetryPublish`로 발행해 같은 `txnId` 레코드가 여러 건 나간다. fake-pg가 인스턴스 하나라는 전제에 기댄다. 기각: 확인 기준을 "레코드 ≥ 1건"으로 완화(중복은 소비자가 흡수하지만 이전 구현과의 비교 기준을 잃는다), PostgreSQL advisory lock(발행 동안 트랜잭션을 잡는다), 처리 중이면 409(`created_at`과 시간으로 판정하고 봇 동작이 늘어난다).
- **같은 키, 다른 본문 → 422 `IDEMPOTENCY_KEY_MISMATCH`.** 재발행 이벤트는 원장에 없는 필드(`merchantId`·`mcc`·`channel`·`country`·`cardMasked`)를 그때 받은 요청에서 채우므로, 본문이 바뀌면 같은 `txnId`로 내용이 다른 이벤트가 나간다. 원장에 있는 `userId`·금액·통화만 비교한다. 원장에 없는 필드까지 막으려면 요청 해시 컬럼이 필요한데, 봇은 항상 같은 본문으로 재시도하므로 두지 않는다.
- **발행 실패는 503 `PG_UNAVAILABLE`이다.** 봇은 같은 키로 재시도한다.
- `approvedAt`은 **마이크로초로 자른다**(`simulatedApprovedAt` 포함). 원장 `TIMESTAMPTZ`가 마이크로초까지라, 자르지 않으면 첫 발행과 재발행의 `approvedAt`이 달라진다. `simulatedApprovedAt`의 미래 시각 검사는 새 판정(3의 새 `AUTHORIZED`)에서만 한다.
- `txnId`의 ULID(48비트 ms 시각 + 80비트 난수, Crockford base32 26자)는 라이브러리 없이 fake-pg `domain`에서 만든다. `Clock`·`Random`을 주입받는다. 실행마다 달라도 되므로(§6.2) seed 재현 대상이 아니다.

**응답 · 오류 · 검증**

| 상태 | 본문 | 언제 |
|---|---|---|
| 200 | `ApiResponse` 봉투 `{"data":{"txnId":"pg_…","approvedAt":"<Instant>"}}` | 첫 승인, 또는 같은 키 재요청(`PUBLISHED` 있음, 원장의 `txnId` · `approvedAt`을 그대로) |
| 400 | `INVALID_PAYMENT_REQUEST` | `Idempotency-Key` 없음 · 36자 UUID 아님, 본문 형식 오류, 새 판정인데 미래 `simulatedApprovedAt` |
| 422 | `IDEMPOTENCY_KEY_MISMATCH` | 같은 키인데 `userId` · 금액 · 통화가 원장과 다름 |
| 503 | `PG_UNAVAILABLE` | 발행 실패, UNIQUE 재조회 3회 초과 |

- **응답에 `status` 필드를 두지 않는다.** 항상 승인이고(§6.2) 402도 없어서 정보가 없다. 봉투는 §6.3 echo와 같은 `libs/shared` `ApiResponse`이고, 오류 본문은 `GlobalExceptionHandler` 형식을 따른다.
- **400은 `INVALID_PAYMENT_REQUEST` 하나다.** 미래 `simulatedApprovedAt`에 별도 코드를 두지 않고 메시지로 구분한다. 봇은 400이면 어느 경우든 실행을 `FAILED`로 끝내므로(§5.1) 코드를 나눠도 봇의 동작이 같다.
- **422는 `libs/kernel`의 `UnprocessableException`으로 낸다.** 기각: 409 `ConflictException`으로 바꾸는 안. IETF Idempotency-Key 초안도 같은 키 · 다른 본문을 422로 두고, 409는 같은 키 요청이 처리 중일 때에 쓴다. fake-pg는 실제 PG 흉내라 의미가 맞는 코드를 남긴다.
- 검사 순서: 형식 검증(본문 형식 → `Idempotency-Key` → 값 규칙) → 원장 조회 · 422 판정 → (새 판정일 때만) 미래 시각 검사. 형식 검증 안의 순서는 어느 것이 먼저 걸려도 400 `INVALID_PAYMENT_REQUEST`라 결과가 같다.
- **본문 형식 오류(필드 누락 · 타입 불일치 · 없는 `channel` · 깨진 JSON)도 400 `INVALID_PAYMENT_REQUEST`다.** WebFlux는 이 경우 메서드에 들어오기 전에 `ServerWebInputException`을 던지므로 WebAdapter가 그 예외를 받아 바꾼다(§8.1).

| 필드 | 규칙 | 근거 |
|---|---|---|
| `Idempotency-Key` | 길이 36을 먼저 보고 `UUID.fromString` | 위 1단계 |
| `userId` | 비어 있지 않음 | contracts `UserId` |
| `amount` | **0보다 크다.** contracts `Money`는 0을 허용하므로 fake-pg domain에서 따로 막는다 | 원장 `chk_payment_ledger_amount_positive` |
| `currency` | `[A-Z]{3}` | contracts `Money` |
| `channel` | `ONLINE` / `OFFLINE` | naming §1 |
| `country` | `[A-Z]{2}` | §3.1 (`KR` 고정) |
| `mcc` | 숫자 4자리 문자열 (0으로 시작할 수 있어 숫자로 바꾸지 않는다) | §8.1 |
| `merchantId` · `cardMasked` | 비어 있지 않음 | - |
| `simulatedApprovedAt` | 벽시계보다 미래면 거부. 새 판정에서만 검사 | §2.4 |

**설정**
- fake-pg producer: `acks=all`, idempotence, `String` 직렬화, `delivery.timeout.ms=10000`, `request.timeout.ms=5000`(`delivery.timeout.ms` ≥ linger + request timeout이어야 한다), `max.block.ms=3000`(브로커가 죽었을 때 `send()`의 메타데이터 대기는 delivery timeout에 들지 않는다), `template.observation-enabled=true`(Kafka trace). DB는 `fds.db.*` ← env `FAKEPG_DB` · `DB_USERNAME` · `DB_PASSWORD`. 배포 compose는 fake-pg를 `infra-net`에 붙이고 `KAFKA_BOOTSTRAP_SERVERS=kafka:9092`를 넣는다.
- **봇의 승인 호출 timeout은 fake-pg `delivery.timeout.ms`보다 길게 둔다** (예: 15s). 짧으면 봇이 끊은 뒤 fake-pg 발행이 성공하는 구간이 늘어 재시도가 잦아진다. `/carry`용 timeout(3000ms)과 따로 둔다.

- 4에서 ack를 못 받았지만 실제로는 기록된 경우, 재시도가 같은 `txnId`로 다시 발행한다. FDS는 멱등이라 문제없다.
- 봇이 재시도를 포기하면 `AUTHORIZED`만 남고, 이벤트가 나갔을 수도 있다. 그 알림은 리포트에서 `UNKNOWN`이 된다.
- **중복은 제약이 막는다.** 같은 키로 요청이 동시에 와서 2·3·5단계 추가가 겹치면 한쪽은 UNIQUE에 막힌다. 추가는 `INSERT … ON CONFLICT DO NOTHING`이라 막힌 쪽은 오류 없이 0행이 되고, 0행이면 1단계부터 다시 읽는다 (§8.1). 판정 기록(`AUTHORIZED`/`DECLINED`)은 키당 하나뿐이라, 같은 키가 승인과 거절을 함께 갖는 일은 없다.
- 기록 하나만 읽어도 무슨 결제인지 알 수 있도록 모든 기록에 `userId`·금액·통화를 싣는다 (원장 행은 자기 완결적이다).

```sql
-- fds_fakepg
CREATE TABLE payment_ledger (
  id               BIGSERIAL    PRIMARY KEY,
  idempotency_key  UUID         NOT NULL,
  entry_type       VARCHAR(32)  NOT NULL,    -- AUTHORIZED | DECLINED | PUBLISHED
  txn_id           VARCHAR(64),              -- DECLINED 이면 NULL
  user_id          VARCHAR(64)  NOT NULL,
  amount           BIGINT       NOT NULL,
  currency         CHAR(3)      NOT NULL,
  approved_at      TIMESTAMPTZ,              -- AUTHORIZED · PUBLISHED 일 때만
  created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),

  CONSTRAINT uq_payment_ledger_key_entry UNIQUE (idempotency_key, entry_type),
  CONSTRAINT uq_payment_ledger_txn_entry UNIQUE (txn_id, entry_type),
  CONSTRAINT chk_payment_ledger_amount_positive CHECK (amount > 0),
  CONSTRAINT chk_payment_ledger_txn_id CHECK ((entry_type = 'DECLINED') = (txn_id IS NULL))
);

-- 판정은 키당 하나: AUTHORIZED 와 DECLINED 가 같은 키에 함께 있을 수 없다.
CREATE UNIQUE INDEX uq_payment_ledger_key_decision
  ON payment_ledger (idempotency_key) WHERE entry_type IN ('AUTHORIZED', 'DECLINED');
```

### 6.2 장애 주입을 두지 않는다
fake-pg는 **결제를 받아 승인하고 이벤트를 정직하게 내보내는 PG 역할만** 한다. 완성하면 더 손대지 않는 안정된 바깥 시스템으로 둔다. 무엇이 터질지는 봇이 정하고(§4 계획 주입, §5.1 즉석 주입), FDS가 그것을 잡는지가 검증 대상이다.

런타임 장애 토글(응답 지연 · 승인 거절 · 이벤트 중복 발행 · 사용자 내 순서 뒤바뀜)을 두지 않고, 실행 명세에도 장애 설정이 없다. 장애 주입으로 검증할 법한 것은 아래에서 확인한다.

| 장애 | 검증 대상 | 확인하는 곳 |
|---|---|---|
| 이벤트 중복 발행 | detection 멱등(`processed`), alert-service UNIQUE | detection·alert 통합 테스트에서 같은 envelope를 토픽에 두 번 넣는다 (F001 §11) |
| 사용자 내 순서 뒤바뀜 | F001 §5.5 "순서가 뒤바뀐 이벤트" | detection 통합 테스트에서 `approvedAt`이 거꾸로 된 레코드를 직접 넣는다 (F001 §11) |
| 응답 지연 | 봇의 타임아웃 · 같은 키 재시도 | fake-pg 테스트(같은 키 재요청이면 같은 `txnId`, 발행 실패 후 재시도)와 봇 테스트로 확인한다 |
| 승인 거절 | 거절 결제는 이벤트 · 정답이 없음 | 거절 규칙을 두지 않는다. 계약에 맞는 요청은 항상 승인한다 (아래) |

- 이 테스트들은 FDS 쪽에서 레코드를 직접 만들어 넣으므로 fake-pg를 거칠 때보다 재현이 정확하다. 장애 주입은 원래도 동시성 때문에 seed로 재현되지 않아 품질 실행에서 쓰지 않았다.
- **승인 판정**: 계약에 맞는 요청은 **항상 승인**한다. 거절 규칙은 두지 않는다. `DECLINED`는 원장 스키마에만 있고 코드에 넣지 않는다. 402 응답도 없다. 원장에서 모르는 `entry_type`을 읽으면 오류로 처리한다.
- **인위적 서버 장애를 두지 않는다.** 503 `PG_UNAVAILABLE`은 실제 실패일 때만 나간다: 발행 실패(§6.1 4단계), UNIQUE 재시도 초과(§6.1). 봇의 같은 키 재시도(§5.1)는 이 실패와 timeout 때문에 둔다.

### 6.3 연결 확인용 `POST /v1/echo`
traffic-bot `/carry`(§5.5)가 부르는 연결 확인용 엔드포인트다. 결제 흐름(§6.1)과 무관하고 DB · Kafka를 건드리지 않는다.

| 항목 | 값 |
|---|---|
| 요청 | `{"message": "..."}` |
| 응답 | 200 `ApiResponse` 봉투 `{"data":{"message":"...","fakePgReceivedAt":"<Instant>","traceId":"<32자 hex 또는 null>"}}`. `message`는 받은 값 그대로, `traceId`는 이 요청을 처리한 span의 traceId (ADR-0018) |
| 시각 | fake-pg handler가 주입한 `Clock`으로 잰다. WebAdapter는 판단하지 않는다 |
| 오류 | 본문 형식 오류는 `libs/shared` `GlobalExceptionHandler`의 처리를 따른다 (별도 에러코드 없음) |
| 구조 | `inbound/web/echo/EchoWebAdapter` → `EchoMessageUseCase`(`EchoCommandHandler`, `Clock` 주입). traceId는 WebAdapter가 `TraceIds.current(tracer)`(`libs/shared`, 코루틴의 `ReactorContext`에 든 observation에서 읽음)로 채운다 |

traffic-bot 쪽 클라이언트는 ADR-0013 "구현 스택"대로 `@HttpExchange`(`suspend`) 인터페이스 + timeout을 명시한 `WebClient`이고, 주소는 `sim.fake-pg.*`(env `FAKEPG_BASE_URL`, §2.7)에서 받는다. 이 클라이언트를 이후 `POST /v1/payments`에도 그대로 쓴다.

## 7. 품질 리포트

### 7.1 결정: 별도 일회성 배치 모듈 `simulation/quality-report`
- **순수 Kotlin CLI**다. Spring도 Ktor 서버도 쓰지 않는다 (`fds.kotlin` + Gradle `application`). 필요할 때 실행하고 리포트를 쓴 뒤 끝난다. **상주 서비스가 아니므로** 메모리 예산(ADR-0008)에 들어가지 않는다.
- FDS 바깥 시스템이다. 불변식 7("FDS 서비스는 정답 토픽을 구독하지 않는다")에서 말하는 "품질 리포트 작업"이 이 모듈이다.
- 패키지 루트는 `com.gijun.fds.qualityreport`.

### 7.2 입력과 처리
| 입력 | 출처 | 읽는 방법 |
|---|---|---|
| 실행 명세 | `sim.run.started.v1` (§5.3) | 대상 `runId`의 명세 1건 |
| 정답 | `sim.ground-truth.recorded.v1` | 실행 시점의 end offset까지 처음부터 읽는다 |
| FDS 판정 | `fds.alert.raised.v1` (공개 이벤트 계약) | 같음 |

- consumer group을 쓰지 않는다. 파티션을 직접 `assign()`하고 offset을 커밋하지 않는다. 몇 번을 돌려도 같은 입력을 읽는다.
- `fds_detection` 등 FDS DB는 **읽지 않는다** (DB-per-service).
- 정답 중 대상 `runId`의 txnId 집합을 만들고, 알림을 그 집합으로 거른 뒤 txnId로 맞춘다.
- **Kafka 보존 기간(7일) 안에 실행해야 한다.** 지난 실행을 다시 채점할 일은 없다(같은 seed로 다시 돌리면 된다, §2.3).

### 7.3 계약 추가 (`sim.ground-truth.recorded.v1`)
`runId`(봇 실행 1회의 식별자, UUIDv7)와 `phase`(`CATCH_UP` / `REALTIME`)를 페이로드에 넣는다 (F001 §7.4). 토픽에는 여러 실행의 이벤트가 섞이기 때문이다.

### 7.4 출력
| 지표 | 범위 |
|---|---|
| 시나리오별 precision / recall, `NORMAL` 오탐률 | `CATCH_UP` (재현 가능한 기준 구간) |
| 룰별 기여도 (`hitRules`, `primaryRuleId` 기준) | `CATCH_UP` |
| 탐지 지연 p50 / p99 (`detectedAt − approvedAt`) | `REALTIME`만 |
| 룰셋 버전 | 리포트 머리에 `ruleSetVersion`을 적는다. 한 실행 안에서 버전이 섞였으면 경고한다 |

- 파일: `reports/<runId>.md`(PR에 붙이는 요약)와 `reports/<runId>.json`(비교용 원자료). `reports/`는 git에서 추적하지 않는다.
- 임계값 변경 PR의 before/after는 **같은 seed로 두 번 실행**해 얻는다. 두 실행 사이에 FDS 상태를 초기화해야 한다 (§7.5).

### 7.5 실행 간 FDS 상태 초기화
봇은 같은 형식의 `userId`를 다시 쓰므로, 초기화하지 않으면 두 번째 실행의 프로필이 첫 실행의 거래로 오염된다.

**결정: 품질 실행은 로컬 compose가 기본(R4), 홈서버 초기화 스크립트는 보조(R1).**

| 측정 | 환경 | 초기화 |
|---|---|---|
| precision / recall / 오탐률 / 룰 기여도 (임계값 PR의 before/after) | **로컬 `infra/compose.yaml`** | 실행마다 `docker compose down -v` 후 새로 띄운다. 볼륨째 지워지므로 따로 지울 것이 없다 |
| 탐지 지연 · 처리량 (F001 §10) | 홈서버 | 하지 않는다. 지연 수치는 이전 상태와 무관하다 |
| 홈서버에서 깨끗한 품질 실행이 꼭 필요할 때 | 홈서버 | R1 스크립트 `infra/sim/reset-fds-state.sh` |

- **왜 로컬이 기본인가**: 판정은 seed와 룰셋만으로 결정되므로(§2.3) precision/recall은 환경과 무관하게 같다. 로컬에서는 깨끗한 상태가 공짜로 생기고, 공유 인프라(`infra-redis`, `infra-postgres`)를 건드리지 않는다.
- **로컬 compose가 기동 때 자동으로 해야 하는 것**: DB·롤 생성(`init-databases.sql`), 서비스별 `infra/db/<svc>/V*.sql` 적용, `create-topics.sh` 실행(파티션 수 포함). 볼륨을 지우면 `rule_set`도 사라지지만, 각 실행이 자기 룰셋 버전을 처음 등록하므로 문제가 없다 (ADR-0012).
- **R1 스크립트 순서** (홈서버, 사람이 실행):
  1. 봇 정지 → detection·alert의 consumer lag이 0이고 `notification_outbox`·`event_outbox`에 `PENDING`이 없을 때까지 기다린다
  2. detection-service, alert-service 정지
  3. Redis: `SCAN MATCH fds:detection:*` → `UNLINK` (공유 Redis이므로 반드시 접두어로만 지운다. `FLUSHDB` 금지)
  4. Postgres(`fds_app`): `TRUNCATE evaluation` / `TRUNCATE alert, alert_case, notification_outbox, event_outbox`. **`rule_set`은 지우지 않는다**
  5. 서비스 기동 → 봇 실행
  - Kafka 토픽은 지우지 않는다. 지난 실행의 이벤트는 이미 소비됐고, 리포트는 `runId`로 거른다.

- **기각**: 실행마다 `userId` 범위 바꾸기(R2)는 공유 Redis에 실행당 약 200MB가 TTL 100일 동안 쌓인다. FDS 관리자 초기화 API(R3)는 FDS에 시뮬레이션 전용 기능을 넣지 않는다는 규칙을 어긴다.
- **시나리오 실행(§5.6)은 R2를 채택한다.** 대기열로 홈서버에서 실행이 연달아 돌아 실행마다 초기화할 수 없고, 실행 규모가 1천 명이라 Redis 비용이 실행당 약 20MB다. userId 형식은 `u_<runKey>_<6자리>`다 (naming §10).

### 7.6 기각한 대안
- **traffic-bot 안에서 채점**: 상주 프로세스가 수십만 건의 상태를 계속 들고 있어야 하고(`mem_limit` 512m), 재시작하면 결과가 사라진다.
- **수동 SQL**: 정답이 DB에 없고, FDS DB를 바깥에서 조인하면 경계를 어긴다.
- **Kafka Connect / ksqlDB**: 홈서버에 없는 인프라라 메모리 예산을 넘는다.

## 8. 앱 내부 구조 (fake-pg · traffic-bot)

두 앱은 FDS 서비스와 같은 Spring Boot(WebFlux + 코루틴) + 헥사고날이다 ([ADR-0013](../adr/0013-spring-hexagonal-for-simulation.md)). 모듈은 `simulation/<app>` 하나(ADR-0019), 패키지 · 네이밍은 CLAUDE.md "서비스 내부 구조"를 그대로 따른다. 구현 스택(`libs/shared` 사용 · `fds-common.yml` 미import · spring-kafka · `@HttpExchange`)은 ADR-0013 "구현 스택"이 정본이다.

### 8.1 fake-pg

| 위치 | 내용 |
|---|---|
| domain `payment` | 결제 원장(naming §1 `PaymentLedger` · `PaymentLedgerEntry` · `PaymentLedgerEntryType` · `PaymentLedgerState` · `PaymentLedgerDecision`). 한 키의 기록들로 현재 상태 판단과 다음 동작 판정, 같은 키 · 다른 본문 판정(§6.1 422), 미래 시각 판정(§2.4), `approvedAt` 마이크로초 절단, `txnId`(ULID) 생성, `amount > 0` 검증 |
| application | 승인 핸들러가 §6.1 1~5단계를 진행한다(아래 "승인 핸들러"). 트랜잭션은 단계마다 `TransactionPort`로 짧게 열고, 발행(4단계)은 트랜잭션 밖이다. 추가가 `Conflict`(UNIQUE 경합)면 1단계부터 최대 3회 다시 읽는다 |
| outbound 포트 | persistence(원장 조회 · 추가, 아래), message(승인 이벤트 발행, ack 대기, 아래) |
| 예외 | `FakePgErrorCode` · `FakePgExceptions.kt`(`shared/domain/exception`): `INVALID_PAYMENT_REQUEST` → `ValidationException`(400), `IDEMPOTENCY_KEY_MISMATCH` → `UnprocessableException`(422), `PG_UNAVAILABLE` → `UnavailableException`(503) |

- **요청 입력 검증은 domain이 `InvalidPaymentRequestException`(400)을 직접 던진다** (ADR-0019). 대상은 `PaymentRequestModel`의 값 검증(`amount > 0` · `mcc` · `country` · 빈 문자열)과 미래 `simulatedApprovedAt`(`ApprovalTime`)이다. 원장 상태 불변식(`PaymentLedgerStateModel.of`의 키 하나 · `AUTHORIZED` 없는 `PUBLISHED`)은 버그이므로 `require` · `check`로 두고 500이 된다.
- **같은 키 · 다른 본문은 예외가 아니라 판정 값(`PaymentLedgerDecision.KeyMismatch`)이다.** 정상 갈래 중 하나라서 `decide`가 sealed 결과로 돌려주고, 핸들러가 `IdempotencyKeyMismatchException`(422)으로 바꾼다.
- 기각: domain은 `require`로 두고 핸들러가 `IllegalArgumentException`을 400으로 바꾸는 안. 변환을 빠뜨리면 `GlobalExceptionHandler`에서 500이 되고, 모듈을 합친 뒤에는 domain이 에러코드를 볼 수 있어 우회할 이유가 없다.

**원장 persistence 포트**

| 포트 | 메서드 | 내용 |
|---|---|---|
| `PaymentLedgerQueryPersistencePort` | `findByIdempotencyKey(UUID): List<PaymentLedgerEntryModel>` | 그 키의 기록 전부. 순서는 보장하지 않는다 (`PaymentLedgerStateModel`이 순서에 의존하지 않는다). `PaymentLedgerStateModel`은 핸들러가 만든다 |
| `PaymentLedgerCommandPersistencePort` | `append(PaymentLedgerEntryModel): LedgerAppendResult` | 기록 한 줄 추가. `LedgerAppendResult`는 `Appended` / `Conflict` sealed 결과다 |

- **UNIQUE 경합은 예외가 아니라 `Conflict`로 돌려준다.** 어댑터는 `insertIgnore`(PostgreSQL `ON CONFLICT DO NOTHING`)로 추가하고, `insertedCount`가 0이면 `Conflict`, 1이면 `Appended`다. CHECK 위반은 `ON CONFLICT`가 막지 않으므로 예외로 그대로 나간다(버그). 핸들러는 `Conflict`면 1단계부터 다시 읽고, 3회를 넘으면 503 `PG_UNAVAILABLE`이다.

| 0행이 되는 제약 | 언제 | 처리 |
|---|---|---|
| `uq_payment_ledger_key_decision` (부분 유니크 인덱스) | 같은 키 `AUTHORIZED` 동시 추가 | `Conflict` |
| `uq_payment_ledger_key_entry` | 같은 키 `AUTHORIZED` 동시 추가, 같은 키 `PUBLISHED` 동시 추가 | `Conflict` |
| `uq_payment_ledger_txn_entry` | 다른 키끼리 `txnId` 충돌 (사실상 없음). 다시 읽으면 새 `txnId`로 풀린다 | `Conflict` |

- 세 제약은 모두 같은 처리라서 어느 제약에 막혔는지는 알 필요가 없다. 같은 키 `AUTHORIZED` 경합은 `key_entry`와 `key_decision`에 함께 걸린다.
- `ON CONFLICT DO NOTHING`은 트랜잭션을 aborted로 만들지 않는다. 그래서 `Conflict` 뒤에도 `write { }`가 정상으로 커밋된다. `PaymentLedgerTableTest`에서 세 제약이 모두 `Conflict`가 되는지, `Conflict` 뒤 커밋과 다음 트랜잭션이 정상인지, CHECK 위반은 예외인지를 본다.
- `Conflict`는 kernel `ConflictException`(409)과 다르다. 밖으로 나가는 응답이 아니라 핸들러 안의 재조회 신호다.
- 기각: 어댑터가 `write { }` 안에서 UNIQUE 위반 예외를 잡아 `ConstraintViolations.nameOf`로 판별하는 안. 위반 뒤 트랜잭션이 aborted가 되어 커밋에서 r2dbc-postgresql이 `PostgresqlRollbackException`을 던지고, 그 예외에는 제약 이름이 없어 재조회 신호로 알아볼 수 없다(실제 PostgreSQL로 확인). savepoint로 추가를 감싸는 안(어댑터가 트랜잭션을 여는 셈이다). 어댑터가 예외를 던지고 핸들러가 `write` 밖에서 판별하는 안(포트가 sealed 결과를 돌려줄 수 없다, code-convention §3.1).

**승인 핸들러** (`application/handler/PaymentCommandHandler`, `AuthorizePaymentUseCase`)

| 항목 | 결정 |
|---|---|
| 주입 | `TransactionPort` · `PaymentLedgerQueryPersistencePort` · `PaymentLedgerCommandPersistencePort` · `PaymentCommandMessagePort` · `TxnIdGenerator` · `Clock` |
| `TxnIdGenerator` 빈 | `UuidV7Generator`와 같은 config에서 `Random.Default`로 등록한다 (code-convention §3.1) |
| 같은 키 줄 세우기 | 키 단위 코루틴 `Mutex` 256칸(`Array(256) { Mutex() }`, `idempotencyKey.hashCode()`로 칸 선택). `withLock` 안에서 1~5단계를 진행한다(§6.1). 기다린 요청은 앞 요청이 끝난 뒤 읽으므로 `Published`를 보고 재발행 없이 200이다 |
| 재시도 | `MAX_ATTEMPTS = 4`(첫 조회 + 다시 읽기 3회). 시도 하나가 `Conflict`면 null을 돌려 다시 읽고, 다 쓰면 `PgUnavailableException`(503). 다시 읽을 때 백오프는 없다 |
| 판정 갈래 | `decide` 결과를 `when`으로 `else` 없이 나눈다. `KeyMismatch` → `IdempotencyKeyMismatchException`(422), `AlreadyPublished` → 원장 값으로 결과, `RetryPublish` → 발행 + `PUBLISHED`, `NewAuthorization` → `ApprovalTime.resolve`(미래 시각 400) · `txnId` 생성 · `AUTHORIZED` 추가(`Conflict`면 다시 읽기) → 발행 + `PUBLISHED` |
| 발행 + `PUBLISHED` | 페이로드를 만들어 발행한다(트랜잭션 밖, 실패하면 503이 그대로 올라간다). 그다음 `write { append(published) }`. 이 추가가 `Conflict`여도 성공이다: `(key, PUBLISHED)`는 하나뿐이고 그 키의 `txnId`도 하나라, 다른 요청이 이미 같은 사실을 적은 것이다 |
| `PUBLISHED` 기록 | `PaymentLedgerEntryModel.authorized(key, txnId, request, approvedAt).published()`로 만든다. `RetryPublish`에서도 같다(`decide`가 `userId` · 금액 · 통화가 같음을 확인했다) |
| 페이로드 | 핸들러의 `private fun authorizedPayload(txnId, approvedAt, request)`. `txnId` · `approvedAt`은 원장, 나머지는 이번 요청에서, `channel`은 `channel.name` (위 message 포트 표) |
| 로그 | 거래마다 INFO를 남기지 않는다. 다시 읽기는 DEBUG, 재시도를 다 써서 503이면 WARN |

- 검사 순서는 §6.1과 같다: 형식 검증(WebAdapter · domain 생성자) → 원장 조회 · 422 → 새 판정일 때만 미래 시각(`ApprovalTime.resolve`는 `NewAuthorization` 갈래에만 있다).
- `Mutex`가 같은 키 경합을 없애므로 3회 재조회는 남는 안전장치다(다른 키끼리 `txn_entry` 충돌 등). 같은 칸을 쓰는 다른 키도 줄을 서지만, 평소 발행은 ms 단위라 256칸이면 충분하다.

**핸들러 테스트** (`PaymentCommandHandlerTest`)

진짜 DB(`TestDatabase.migrated("fake-pg")` + 원장 어댑터)와 발행 대역 `FakePaymentCommandMessagePort`(받은 페이로드를 쌓고, 정한 횟수만큼 `PgUnavailableException`을 던진다)를 쓴다.

| 테스트 | 확인 |
|---|---|
| 첫 승인 | 결과 `txnId` · `approvedAt`, 원장 2행, 발행 1건, 페이로드 필드 |
| 같은 키 재요청 | 같은 결과, 발행 수가 늘지 않는다 |
| 같은 키 · 다른 금액 | 422, 발행 없음 |
| 발행 실패 후 재시도 | 첫 요청 503 · 원장은 `AUTHORIZED`만. 재시도하면 같은 `txnId`로 발행되고 `PUBLISHED`가 추가된다 |
| 재발행 필드 | 재시도 요청의 `merchantId`가 바뀌면 페이로드는 재시도 요청 값이다 |
| 미래 시각 | 새 판정이면 400 · 원장 0행. 이미 `AUTHORIZED`가 있으면 미래 시각이어도 재발행에 성공한다 |
| 경합 | `Conflict`를 N번 돌려주는 append 대역: 1번이면 성공, 4번이면 503 |
| 병렬 8건 | 전부 같은 `txnId`, 원장 2행, 발행 1건 |

**승인 이벤트 message 포트**

| 포트 | 메서드 | 내용 |
|---|---|---|
| `PaymentCommandMessagePort` (`PaymentMessagePorts.kt`) | `publishTransactionAuthorized(TransactionAuthorizedV1): Unit` | `payment.transaction.authorized.v1` 발행, ack 대기. 실패하면 `PgUnavailableException`(503) |

| 누가 | 하는 일 |
|---|---|
| 핸들러 | 페이로드를 만든다. `txnId` · `userId` · 금액 · 통화 · `approvedAt`은 원장 `AUTHORIZED` 기록에서, `merchantId` · `mcc` · `channel` · `country` · `cardMasked`는 이번 요청에서 채운다 (§6.1 재발행 규칙) |
| 어댑터 | envelope(`eventId` 새 UUIDv7, `occurredAt = payload.approvedAt`, `producer = "fake-pg"`), `ContractJson` 직렬화, key = `userId`, 레코드 timestamp 미지정, `send()` ack 대기 |

- **페이로드 조립은 핸들러가 한다.** "어느 필드를 원장에서, 어느 필드를 요청에서 채우는가"가 §6.1 규칙이라 핸들러 테스트(발행 대역)로 확인해야 한다. 어댑터는 전송만 한다. 기각: 포트가 `PaymentLedgerEntryModel` · `PaymentRequestModel`을 받고 어댑터가 매핑하는 안(그 규칙이 어댑터로 내려가 핸들러 테스트에서 보이지 않는다).
- **발행 실패는 예외다.** 어댑터는 Kafka 전송 실패(`KafkaException`, ack 타임아웃, `max.block.ms` 메타데이터 대기 실패)만 잡아 `PgUnavailableException`으로 바꾼다. 직렬화 실패는 버그라 잡지 않는다(500). `CancellationException`은 다시 던진다. 핸들러는 잡지 않는다. 예외가 올라가면 `PUBLISHED`를 추가하지 않으므로 `AUTHORIZED`만 남고, 재시도가 §6.1 3단계에서 그 기록을 재사용한다. 기각: `Published` / `Failed` sealed 결과(`Conflict`와 달리 핸들러가 이어 갈 갈래가 없고 503으로 끝난다, naming §2.3 `publish<Event>` → `Unit`).
- **`eventId`는 발행 시도마다 새로 만든다.** 같은 `txnId`가 두 번 나갈 수 있다(브로커에는 들어갔는데 ack 타임아웃, `PUBLISHED` 추가 전 종료). 소비자는 `txnId`로 중복을 판별한다(F001 `processed`, 결정적 `alertId`). 기각: 원장에 `event_id` 컬럼 추가(V2 마이그레이션이 필요하고 얻는 것이 없다), `txnId`로 만든 UUIDv5(naming §10 UUIDv7 규칙과 어긋난다).
- `eventId` 생성기는 `libs/shared`의 `UuidV7Generator`이고 어댑터가 쓴다. 시각은 발행 시점의 벽시계다(`approvedAt` 아님).

**UUIDv7 생성기** (`com.gijun.fds.shared.infrastructure.id.UuidV7Generator`)

| 항목 | 결정 |
|---|---|
| 모양 | `class UuidV7Generator(clock: Clock, random: Random)`, `fun next(): java.util.UUID`. envelope에 넣을 때 어댑터가 `toString()` 한다 |
| 비트 (RFC 9562 §5.7) | 48비트 `clock.millis()` · version `0111` · 12비트 난수 · variant `10` · 62비트 난수. 난수 74비트는 `random.nextBytes(10)`에서 자른다 |
| 같은 ms 안 순서 | 보장하지 않는다. 난수만 다르다 (`TxnIdGenerator`와 같은 수준). 처리 순서는 파티션 offset이 정한다 |
| 빈 | 앱이 `ClockConfig` 옆에서 `UuidV7Generator(clock, Random.Default)`로 등록한다 |
| 테스트 (`UuidV7GeneratorTest`) | `version() == 7` · `variant() == 2`, 앞 48비트가 고정 시계 ms, 1ms 늦은 값이 문자열로 뒤에 온다, 같은 시계 · seed면 같은 값, 같은 ms 안 연속 두 값이 다르다 |

- 위치가 `shared/infrastructure`인 이유: 쓰는 곳이 어댑터뿐이다. application · domain은 import하지 않는다.
- 기각: `rand_a` 12비트를 카운터로 쓰는 단조 증가(RFC 9562 method 1). 마지막 ms와 카운터를 상태로 들고 동시 요청 사이에서 잠가야 하는데, 얻는 것은 같은 ms 안 정렬뿐이다.
- 기각: `libs/shared` 자동 설정(`@ConditionalOnMissingBean`). Spring 기능이 아닌 평범한 클래스이고, 자동 설정이 앱의 `Clock` 빈에 의존하게 된다.
- 기각: 표준 라이브러리 · 외부 라이브러리 생성 함수. 시계를 주입받지 못해 고정 시각 테스트와 스냅샷 비교를 할 수 없다.
- 기동 시 `RequiredTopics(FdsTopics.PARTITIONS.filterKeys { it == FdsTopics.TRANSACTION_AUTHORIZED_V1 })`로 파티션 수를 검증한다. 빈은 `shared/infrastructure/config/KafkaTopicConfig`에 둔다. 파티션 수는 contracts `FdsTopics.PARTITIONS`가 정본이라 숫자를 다시 쓰지 않는다.

**승인 이벤트 message 어댑터**

| 항목 | 결정 |
|---|---|
| 위치 · 이름 | `infrastructure/adapter/outbound/message/PaymentMessagePortAdapters.kt`의 `PaymentCommandMessageAdapter : PaymentCommandMessagePort` (`@Component`, naming §2.2) |
| 주입 | `KafkaTemplate<String, String>`(Boot 자동 설정) · `UuidV7Generator` |
| 상수 | `TOPIC = FdsTopics.TRANSACTION_AUTHORIZED_V1` · `PRODUCER = "fake-pg"` (companion) |
| 직렬화 | `ContractJson.write(EventEnvelope.forTopic(...))`를 `try` **밖**에서 한다. Jackson 실패는 버그라 500으로 나간다 |
| 전송 | `kafkaTemplate.send(TOPIC, payload.userId.value, json).await()`. timestamp 인자가 없는 형태라 레코드 timestamp는 producer가 정한다(CreateTime). `ProducerRecord`를 직접 만들지 않는다 |
| 잡는 예외 | spring `KafkaException`(비동기 실패: future가 `KafkaProducerException`으로 끝난다. ack 타임아웃 · `delivery.timeout.ms` · `max.block.ms`) · Apache `KafkaException`(`send()` 동기 실패). 둘 다 `PgUnavailableException`으로 바꾼다. 이름이 같아 import alias를 쓴다. `CancellationException`은 먼저 다시 던진다 |
| trace | `spring.kafka.template.observation-enabled: true`가 producer span과 `traceparent` 헤더를 싣는다. 어댑터는 tracing API를 쓰지 않는다 |
| 로그 | 발행마다 INFO를 남기지 않는다(code-convention §7). 실패만 WARN(봇 재시도로 복구된다) |

- 요청이 취소되면 `await()`가 future를 cancel해도 레코드는 나갈 수 있다. 원장에 `AUTHORIZED`만 남아 재시도가 다시 발행하고, 같은 `txnId` 중복은 소비자가 흡수한다(위 `eventId` 규칙). 따로 처리하지 않는다.

**어댑터 테스트** (`PaymentCommandMessageAdapterTest`, 브로커 없음)

spring-kafka `MockProducerFactory` · `MockProducer`로 `KafkaTemplate`을 만들고, 고정 `Clock` · seed `Random`으로 `UuidV7Generator`를 만든다. 실제 브로커 발행은 M0-01 curl 확인에서 본다.

| 테스트 | 확인 |
|---|---|
| 스냅샷 | value JSON 트리에서 `eventId`를 뺀 나머지가 contracts 스냅샷 `payment.transaction.authorized.v1.json`과 같다 |
| `eventId` | version 7 UUID이고 앞 48비트가 고정 시계 ms다 |
| 레코드 | topic, key = `userId`, `timestamp() == null` |
| 실패 | `MockProducer.errorNext(TimeoutException)`이면 `PgUnavailableException` |

- 스냅샷은 contracts **testFixtures**(`src/testFixtures/resources/snapshots/`)에 두고 `ContractSnapshots.read(topic)`로 읽는다. 발행 앱 테스트와 contracts `ContractSnapshotTest`가 같은 파일을 본다.
- 스냅샷 비교에서 `eventId`를 빼는 이유: 스냅샷 값은 손으로 쓴 고정값이라 seed로 만들 수 없다. 기각: 스냅샷 `eventId`를 생성기 출력으로 바꾸는 안(contracts 스냅샷이 fake-pg 생성기 구현에 묶인다).
- 전체 컨텍스트를 띄우는 테스트(`EchoWebAdapterTracingTest`)는 브로커가 없으므로 `FdsKafkaAutoConfiguration`을 `spring.autoconfigure.exclude`에 넣는다. 넣지 않으면 `KafkaTopicVerifier`가 기동 때 실패한다.

**결제 WebAdapter** (`infrastructure/adapter/inbound/web/payment/PaymentWebAdapter`, `POST /v1/payments`)

| 항목 | 결정 |
|---|---|
| 주입 | `AuthorizePaymentUseCase`만 |
| 메서드 | `suspend fun authorizePayment(@RequestHeader(IDEMPOTENCY_KEY, required = false) idempotencyKey: String?, @RequestBody request: AuthorizePaymentRequest): ApiResponse<PaymentAuthorizationResponse>` |
| 응답 | 200(같은 키 재요청도 200), `ApiResponse.ok(PaymentAuthorizationResponse.from(result))`. `status` 필드 없음(§6.1) |
| 헤더 | `required = false`인 `String?`로 받아 `IdempotencyKeyHeader.parse(raw): UUID`(`dto/PaymentDtos.kt`의 `private object`)로 바꾼다. null · 길이 36 아님 · `UUID.fromString` 실패는 각각 메시지가 다른 `InvalidPaymentRequestException`이다. 헤더 이름 상수 `IDEMPOTENCY_KEY`도 이 파일에 둔다 |
| 본문 형식 오류 | 컨트롤러 안 `@ExceptionHandler(ServerWebInputException::class)`가 400 `INVALID_PAYMENT_REQUEST` + 고정 문구("결제 요청 본문 형식이 올바르지 않습니다")로 돌려준다. Jackson 원문 메시지는 응답에 싣지 않고 DEBUG 로그로만 남긴다 |
| 로그 | 성공은 남기지 않는다. 400 · 422 · 503은 `GlobalExceptionHandler`가 처리한다 |

| DTO (`dto/PaymentDtos.kt`) | 필드 | 매핑 |
|---|---|---|
| `AuthorizePaymentRequest` | `userId: String` · `merchantId: String` · `mcc: String` · `amount: Long` · `currency: String` · `channel: Channel` · `country: String` · `cardMasked: String` · `simulatedApprovedAt: Instant?` | `toCommand(key: UUID)` → `AuthorizePaymentCommand(key, PaymentRequestModel(...))` |
| `PaymentAuthorizationResponse` | `txnId: String` · `approvedAt: Instant` | `companion from(result)` |

- 요청 필드는 non-null 타입이고 `channel`은 domain enum으로 바로 받는다. 없거나 null이거나 없는 값이면 Jackson이 실패하고 위 처리기가 400으로 바꾼다. DTO에서 필드를 하나씩 검사하지 않는다.
- 값 규칙(`amount > 0` · `mcc` · `country` · 빈 문자열)은 DTO에서 다시 보지 않는다. `PaymentRequestModel` 생성자와 contracts `Money` · `UserId`가 막는다.
- 헤더를 `required = true`로 두지 않는 이유: 없을 때 Spring 예외가 되어 고정 문구로만 나가고 "없음 / 36자 아님 / UUID 아님"을 구분하지 못한다.
- 기각: DTO 필드를 전부 nullable로 두고 `toCommand`에서 검사하는 안(깨진 JSON · 타입 불일치는 여전히 500이라 처리기가 어차피 필요하다). shared `GlobalExceptionHandler`만으로 처리하는 안(shared는 `FakePgErrorCode`를 몰라 공통 코드가 나가고 §6.1의 "400은 `INVALID_PAYMENT_REQUEST` 하나"와 어긋난다). 컨트롤러 안 처리기는 advice보다 먼저 적용되므로 shared의 공통 400(code-convention §6)과 함께 있어도 된다.

**WebAdapter 테스트** (`PaymentWebAdapterTest`)

`WebTestClient.bindToController(adapter).controllerAdvice(GlobalExceptionHandler())`와 UseCase 대역(받은 커맨드를 기록하고 정한 예외를 던진다)을 쓴다.

| 테스트 | 확인 |
|---|---|
| 성공 | 200, `{"data":{"txnId","approvedAt"}}`, `status` 없음, 커맨드의 키 · 필드 |
| 헤더 없음 · `1-2-3-4-5` · 36자지만 UUID 아님 | 400 `INVALID_PAYMENT_REQUEST`, UseCase 호출 없음 |
| 필드 누락 · `channel: "CARD"` · 깨진 JSON · `amount: "abc"` | 400 `INVALID_PAYMENT_REQUEST`, UseCase 호출 없음 |
| `amount: 0` · `mcc: "57"` | 400 (domain 생성자) |
| UseCase가 422 · 503을 던진다 | 그 상태와 `IDEMPOTENCY_KEY_MISMATCH` · `PG_UNAVAILABLE` |

### 8.2 traffic-bot

| domain 애그리거트 | 내용 |
|---|---|
| `clock` | `SimulationClock`: 가상 now, `CATCH_UP` → `REALTIME` 전환 (벽시계는 `Clock` 주입) |
| `persona` | `Persona` · `PersonaSpecModel` · 금액 · 도착 sampler |
| `user` | 사용자 · 집단 · 승인 이력. 자격(`n`, `spanDays`)과 90일 최대치 (§4.1) |
| `scenario` | 주입 계획: seed → 사용자별 주입 (§4.1) |
| `payment` | 거래 1건(사용자 · 순번 · 금액 · 가상 시각 · 시나리오), 결정적 `Idempotency-Key` (§4.2) |
| `run` | 실행 명세 · 상태 · 진행 · `RunRandom` |

- **난수는 `RunRandom` 한 곳에서만 만든다.** seed와 사용자 번호로 사용자별 `Random`을 파생하고, sampler · planner는 `Random`을 인자로만 받는다. 작업자가 여러 개라 전역 난수 하나를 나눠 쓰면 소비 순서가 실행마다 달라져 §2.3 재현성이 깨진다. 503 재시도는 난수를 소비하지 않는다.
- application은 **실행 제어**(시작 · 조회 · 대기열 · 취소 · 상태 전이 · 409, §5.1 · §5.6)와 **거래 생성 · 전송**(사용자별 다음 거래, 처리량 상한, 작업자, 재시도, 정답 발행)을 다른 핸들러로 나눈다. 테스트 대상이 다르다: 앞은 상태 전이와 409, 뒤는 사용자별 순서와 재현성.
- outbound 포트: fake-pg client(`@HttpExchange`, 200 · 400 · 422 · 503을 결과 타입으로 바꾼다, ADR-0013), message(정답 · 실행 명세 발행).
- 에러코드는 `TrafficBotErrorCode`(`shared/domain/exception`)다. `FAKE_PG_UNAVAILABLE`(503, `FakePgUnavailableException`)은 연결 확인(`/carry`)에서 fake-pg에 닿지 못했을 때 낸다. `EchoQueryClientAdapter`가 `WebClientException`(연결 실패 · timeout · 2xx 아님)을 이 예외로 바꾼다. 결제 승인은 예외가 아니라 결과 타입이다(아래).

**fake-pg 승인 클라이언트**

| 항목 | 결정 |
|---|---|
| 포트 | `PaymentCommandClientPort.authorizePayment(idempotencyKey: UUID, request: PaymentClientRequest): PaymentClientResult` (`application/port/outbound/client/PaymentClientPorts.kt`) |
| 결과 | sealed `PaymentClientResult`: `Approved(txnId, approvedAt)` · `Rejected(code, message)`(400 · 422, 다시 보내도 같다) · `Unavailable(reason)`(503 · 그 밖의 5xx · timeout · 연결 실패, 같은 키로 다시 보낼 수 있다) |
| HTTP | `FakePgPaymentHttpClient`(`@HttpExchange`, `@PostExchange("/v1/payments")`, `suspend`, `Idempotency-Key` 헤더 + 본문). `/carry`용 `FakePgHttpClient`와 따로 둔다 |
| timeout | 승인용 `WebClient`를 따로 만든다. response timeout은 `sim.fake-pg.payment-response-timeout-millis`(15000)이고 fake-pg `delivery.timeout.ms`(10초)보다 길어야 한다. 짧으면 fake-pg가 아직 ack를 기다리는 동안 봇이 재시도해 같은 키 요청이 겹친다. connect timeout과 주소는 `sim.fake-pg.*`를 같이 쓴다 |
| 어댑터 | `PaymentCommandClientAdapter`(`outbound/client/fakepg/`). 상태 코드와 예외를 결과 타입으로 바꾸는 일만 한다. 재시도는 application이 한다(§5.1) |

- 결과 타입으로 돌려주는 이유: 400 · 422 · 503은 봇에게 정상 갈래다(실행을 `FAILED`로 끝내거나 같은 키로 재시도한다, §5.1). 예외로 올리면 핸들러가 `catch`로 갈래를 나누게 된다.
- **연결 확인 결제**(`RequestSmokePaymentUseCase`, §5.5 `/pay` · §5.1 `POST /api/sim/payments`)가 이 포트의 첫 사용처다. 핸들러는 설정 `sim.smoke-payment.*`와 받은 금액 · 키로 요청을 만들어 포트를 한 번 부르고 결과를 그대로 돌려준다. 시나리오 실행이 생기면 UseCase · 두 입구 · 설정을 지우고 포트와 클라이언트는 남긴다.

**domain 모델과 타입**

| 대상 | 타입 | 이유 |
|---|---|---|
| 공용 값 | contracts `UserId` · `TxnId` · `Money` · `Scenario` · `SimulationPhase` | 봇에 같은 타입을 다시 만들지 않는다 |
| 거래 금액 | `Money` | 금액에 부동소수점 금지 |
| 금액 파라미터 (중앙값 · 고정 금액) · 이력 금액 | `Long` (KRW) | `PersonaSpecV1`과 같다. 이력은 KRW만이라 통화를 들고 다니지 않는다 |
| 통계 값 (σ · λ · spike 배수 · drift 배수) | `Double` | 계산할 때만. `Double → Long` 금액 변환은 **한 함수**(100원 반올림, 최소 100원)에서만 한다 |
| 시각 | `Instant` (UTC, 마이크로초 절단) | fake-pg가 `approvedAt`을 마이크로초로 자르므로 보낸 값과 응답 값을 같게 한다 |
| 간격 · 기간 | `Duration` | 일수 설정(`catchUpDays` · `windowDays` · `minSpanDays`)은 계약과 같이 `Int`로 받고 비교할 때 바꾼다 |
| `runId` · `Idempotency-Key` | `java.util.UUID` | fake-pg 원장과 같다. v7은 `kotlin.uuid.Uuid`로 만든 뒤 바꾸고, 계약으로 낼 때 `toString()` |
| `merchantId` · `mcc` · `cardMasked` · `country` | `String` | `mcc`는 0으로 시작할 수 있다 |
| 카운터 · 계획 수량 · rate | `Long` · `Int` · `Int`(≥ 1) | |
| 난수 | `kotlin.random.Random` 인자 | `RunRandom`에서만 만든다 |

| 패키지 | 모델 |
|---|---|
| `run` | `RunSpecModel`(`toRunStartedV1()`) · `RunRandom`(`forPopulation` · `forPlan` · `forUser(index)` · `forRealtime`, SplitMix64로 스트림 분리) · `RunStatus` · `RunProgressModel`(조회용 불변 스냅샷, 실제 카운터는 application) |
| `clock` | `SimulationClock`(`start` · `now` · `phaseAt` · `advanceTo`, 벽시계를 넘으면 거부) |
| `persona` | `Persona` · `PersonaSpecModel`(`toSpecV1()`) · `MerchantModel` · `AmountSampler`(Box–Muller 직접 구현: Kotlin `Random`에 `nextGaussian`이 없다) · `ArrivalSampler` |
| `user` | `UserModel` · `UserCohort` · `Channel` · `UserPopulation` · `EligibilityRule` · `ApprovalHistoryModel`(`ApprovalRecord` 목록) · `UserTrafficModel`(`nextAt` · `next(phase)` · `onApproved`) |
| `scenario` | `InjectionModel` · `DriftModel`(`multiplierAt` · `scenarioAt`) · `InjectionPlanModel`(키 = 사용자 `index`) · `InjectionPlanner` |
| `payment` | `PaymentModel`(`simulatedApprovedAt`은 `phase`에서 파생, `toGroundTruth(runId, txnId)`) · `IdempotencyKeys`(`UUID.nameUUIDFromBytes`, v3) |

- 불변 모델은 `data class`, 상태가 바뀌는 것(`UserTrafficModel` · `ApprovalHistoryModel` · `SimulationClock`)은 상태를 `private`으로 둔 `class`다. 사용자별 상태는 작업자 하나만 만지므로 동기화하지 않는다.
- 거래 한 건(`PaymentModel`)은 보내기 전에 전부 정한다. 재시도는 같은 객체를 다시 보내고 난수를 소비하지 않는다.
- 검증 실패는 fake-pg와 같다(§8.1): 요청 입력 검증은 domain이 `ValidationException`을 상속한 앱 예외(400)를 직접 던지고, 불변식 · 설정 검증(`PersonaSpecModel` · `EligibilityRule`)은 `require` · `check`다.
