# SIM001. 트래픽 시뮬레이션 (traffic-bot · fake-pg)

> 상태: Draft · 작성: 2026-10-18 · 관련: [F001 §9](F001-amount-anomaly-detection.md#9-품질-측정-봇-ground-truth), [ADR-0002](../adr/0002-ktor-for-simulation.md)

FDS 바깥 시스템(봇, 가짜 PG)의 설계 문서다. FDS 서비스는 이 문서의 어떤 사정도 알면 안 된다. **FDS 코드에 시뮬레이션 전용 분기를 넣지 않는다.**

## 1. 범위

| 절 | 내용 | 상태 |
|---|---|---|
| §2 | 시뮬레이션 시계와 콜드스타트 (따라잡기 구간) | **결정됨** (2026-10-18) |
| §3 | 페르소나와 금액 분포 | M1 설계에서 |
| §4 | 시나리오 주입과 정답 발행 시점 | M1 설계에서 (시나리오 목록은 F001 §9) |
| §5 | 제어 API (rate, 시나리오, 시작/정지) | M1 설계에서 |
| §6 | fake-pg 지연·실패 주입 | M1 설계에서 |
| §7 | 품질 리포트 (`simulation/quality-report`), 실행 간 FDS 상태 초기화 | **결정됨** (2026-10-18) |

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

### 2.3 재현성
- 봇 입력은 `seed`와 `T0`다. 같은 seed면 따라잡기 구간의 거래열은 **`T0`만큼 평행 이동한 것과 같다**(상대 시각이 같다).
- FDS의 판정은 상대 시각(`approvedAt − W`, `spanDays`, cooldown)에만 기대므로, 따라잡기 구간의 판정과 품질 리포트는 실행마다 같다.
- `REALTIME` 구간은 벽시계에 묶여 있어 재현 대상이 아니다. **품질 리포트의 기준 구간은 `CATCH_UP`이다.**

### 2.4 fake-pg 계약
- 결제 요청에 선택 필드 `simulatedApprovedAt`을 둔다. 있으면 fake-pg는 그 값을 `approvedAt`으로 쓰고, 없으면 자기 시계를 쓴다. 봇은 `CATCH_UP` 구간에서만 이 필드를 보낸다.
- fake-pg는 `simulatedApprovedAt`이 벽시계보다 미래면 요청을 거부한다.
- 이 필드는 fake-pg의 HTTP 요청에만 있다. Kafka 페이로드(`TransactionAuthorizedV1`)는 바뀌지 않는다. FDS는 `approvedAt`이 시뮬레이션 값인지 알 수 없다.

### 2.5 지켜야 할 것 (FDS 바깥 · 인프라)
| 항목 | 규칙 | 이유 |
|---|---|---|
| Kafka 레코드 timestamp | **발행 시각(기본 CreateTime)을 그대로 둔다.** `ProducerRecord`에 `approvedAt`을 timestamp로 넣지 않는다 | 토픽 보존 기간이 7일이라, timestamp가 90일 전이면 들어오자마자 삭제 대상이 된다 |
| 사용자별 순서 | 가상 시계 하나로 전체 사용자를 진행하고, 시각 순서대로 발행한다 | 키가 `userId`라 같은 사용자의 거래는 같은 파티션에 시각 순서로 쌓인다. 순서가 뒤집히면 baseline이 달라진다 |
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

### 2.7 설정 (봇, HOCON)
| 키 | 기본값 | 뜻 |
|---|---|---|
| `sim.seed` | (필수) | 난수 seed |
| `sim.clock.catch-up-days` | `90` | 따라잡기 길이 (F001 `W`와 같게 유지) |
| `sim.clock.catch-up-tps` | `500` | 따라잡기 구간 처리량 상한 |

### 2.8 기각한 대안
- **실시간으로만 기다리기**: 리포트 한 번에 몇 주가 걸리고 seed 재현이 사실상 안 된다.
- **개발 환경에서 자격 임계값 낮추기**: 운영과 다른 룰을 측정하게 되고, 콜드스타트 경로(R-AMT-003)를 검증할 수 없다.
- **프로필 직접 주입**: 봇이 detection 소유 데이터에 쓰게 되어 ADR-0005 위반이고, 실제 처리 경로를 거치지 않는다.
- **계속 가속하는 시계**: `approvedAt`이 미래가 되어 지연 지표가 음수가 되고 미래 파티션이 필요해진다.

## 7. 품질 리포트

### 7.1 결정: 별도 일회성 배치 모듈 `simulation/quality-report`
- **순수 Kotlin CLI**다. Spring도 Ktor 서버도 쓰지 않는다 (`fds.kotlin` + Gradle `application`). 필요할 때 실행하고 리포트를 쓴 뒤 끝난다. **상주 서비스가 아니므로** 메모리 예산(ADR-0008)에 들어가지 않는다.
- FDS 바깥 시스템이다. 불변식 7("FDS 서비스는 정답 토픽을 구독하지 않는다")에서 말하는 "품질 리포트 작업"이 이 모듈이다.
- 패키지 루트는 `com.gijun.fds.qualityreport`.

### 7.2 입력과 처리
| 입력 | 출처 | 읽는 방법 |
|---|---|---|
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

**결정 (2026-10-18): 품질 실행은 로컬 compose가 기본(R4), 홈서버 초기화 스크립트는 보조(R1).**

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

### 7.6 기각한 대안
- **traffic-bot 안에서 채점**: 상주 프로세스가 수십만 건의 상태를 계속 들고 있어야 하고(`mem_limit` 512m), 재시작하면 결과가 사라진다.
- **수동 SQL**: 정답이 DB에 없고, FDS DB를 바깥에서 조인하면 경계를 어긴다.
- **Kafka Connect / ksqlDB**: 홈서버에 없는 인프라라 메모리 예산을 넘는다.
