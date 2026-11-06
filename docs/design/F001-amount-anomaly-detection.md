# F001. 평소 대비 이상 금액 탐지 및 알림

> 상태: Draft · 작성: 2026-10-16 · 관련 ADR: 0003, 0004, 0005, 0006, 0007, 0008, 0010, 0011, 0012

## 1. 문제 정의

> 평소 한 번에 **최대 10만 원** 정도 쓰던 사용자가 갑자기 **100만 원**을 결제했다.

"평소"는 **사용자 개인**을 기준으로 정의해야 한다. 전체 평균을 쓰면 안 된다. 고액 소비자의 100만 원은 정상이고, 학생의 30만 원은 이상일 수 있다.

### 1.1 목표 (In scope)
- 승인된 거래 1건을 사용자 개인 baseline과 비교해 **금액 이상**을 판정한다.
- 판정 근거(reason code + baseline 수치)를 담은 알림을 만든다.
- 알림을 저장·중복 억제하고, `NotificationPort`로 내보낸다.
- 봇의 정답 데이터로 탐지 품질을 측정한다.

### 1.2 비목표 (Out of scope, 이후 기능 후보)
| 항목 | 여기서 다루지 않는 이유 | 후보 |
|---|---|---|
| 분할 결제 (100만 = 10만 × 10회, 5분 안에) | 건별 금액 룰로는 못 잡는다. velocity 계열 | F002 |
| 해외/신규 가맹점/새벽 시간대 | 다른 feature 축 | F003+ |
| 승인 차단 (pre-auth) | 동기 경로, latency budget 설계가 따로 필요 | Phase 2 |
| 취소/환불 반영 | 이벤트 모델 확장이 필요 | F001 후속 |
| 점진적 증가(drift) | 매주 10%씩 오르는 소비는 **이상이 아니라고 정의**한다 | - |

## 2. 용어

| 용어 | 정의 |
|---|---|
| Baseline / 프로필 | 사용자의 최근 정상 거래 금액 분포 요약 |
| 관측 윈도우 `W` | baseline 계산에 쓰는 기간. 기본 90일 (이벤트 시간 기준) |
| 표본 수 `n` | 윈도우 안에서 baseline에 **포함되는** 거래 수 |
| Pending 거래 | 알림이 나갔지만 운영자 판정이 아직 없는 거래. baseline에서 **제외**한다 |
| Rule set version | 임계값 묶음의 버전. 모든 판정에 기록해서 재현할 수 있게 한다 |

## 3. 흐름

```mermaid
sequenceDiagram
  autonumber
  participant BOT as traffic-bot
  participant PG as fake-pg
  participant K as Kafka
  participant DET as detection-service
  participant R as Redis
  participant DB as PG(fds_detection)
  participant ALR as alert-service
  participant N as NotificationPort

  BOT->>PG: POST /v1/payments
  PG-->>BOT: 200 APPROVED (txnId)
  PG->>K: payment.transaction.authorized.v1 (key=userId)
  K->>DET: consume (partition = hash(userId))
  DET->>R: 멱등 체크 fds:detection:profile:{u}:processed (txnId)
  alt 이미 처리됨
    DET->>K: offset commit (skip)
  else 처음
    DET->>R: 프로필 snapshot 조회
    DET->>DET: 룰 평가 (순수 함수)
    DET->>DB: evaluation 기록 (모든 거래)
    opt 이상 판정
      DET->>K: fds.alert.raised.v1 (alertId 결정적) — ack 대기
    end
    DET->>R: 프로필 반영 + processed 마킹 (Redisson RBatch 원자 모드)
    DET->>K: offset commit
  end
  K->>ALR: consume
  ALR->>ALR: UNIQUE(alert_id) insert + cooldown 병합 (DB 조회)
  ALR->>ALR: outbox(notification) 같은 트랜잭션
  ALR->>N: outbox relay → notify()
```

## 4. 핵심 설계 결정

### 4.1 프로필을 누가 소유하는가 — detection-service ([ADR-0005](../adr/0005-profile-ownership.md))

처음 떠오르는 안은 profile-service를 따로 두고, 같은 토픽을 서로 다른 consumer group으로 소비하는 것이다. **이 안은 틀렸다.**

```
t0: profile-service가 100만 원 거래를 먼저 반영 → max = 1,000,000
t1: detection-service가 같은 거래를 평가 → ratio = 1.0 → 탐지 실패
```

두 consumer group 사이에는 순서 보장이 없다. 그래서 **평가 대상 거래가 자기 자신의 baseline을 오염시킬 수 있다.** 해결책:

- 프로필 읽기 → 평가 → 프로필 갱신을 **한 서비스, 한 파티션 consumer 안에서 직렬로** 처리한다.
- 토픽 키가 `userId`라서 같은 사용자의 거래는 같은 파티션, 같은 스레드/코루틴에서 순서대로 처리된다.
- 다른 서비스가 프로필이 필요하면 이벤트에 실린 snapshot을 쓴다. 나중에 조회 API가 필요해지면 detection-service가 제공한다.

### 4.2 이상 판정된 거래는 baseline에 넣지 않는다

사기 거래를 baseline에 넣으면 max가 100만 원으로 올라가고, **두 번째 사기 결제는 정상으로 판정된다.** 그래서:

| 거래 상태 | baseline 포함 여부 |
|---|---|
| 정상 판정 | 포함 |
| 이상 판정, 피드백 대기 (PENDING) | **제외** |
| 운영자가 `LEGIT` 레이블 | 그때 포함 (`fds.alert-case.labeled.v1`로 반영) |
| 운영자가 `FRAUD` 레이블 | 계속 제외 |

트레이드오프: 아무도 검토하지 않은 정상 고액 결제(가전 구매 등)가 계속 제외되면, 비슷한 금액에서 반복 오탐이 난다. Phase 1은 이 리스크를 감수한다. 자동 승격 정책(N일 무응답 시 포함)은 M5에서 다시 본다.

### 4.3 승인 이후 비동기 탐지 ([ADR-0004](../adr/0004-async-post-auth-detection.md))

Phase 1은 알림만 하므로 결제 경로 latency에 관여하지 않는다. 대신 **"늦게라도 반드시 평가한다"** 를 보장한다.
Redis 장애 시 fail-open(평가 생략)하지 않는다. 파티션을 pause하고 lag 알람을 띄운다.

## 5. 탐지 로직

### 5.1 Baseline feature

윈도우 `W=90d` 안의 **포함 대상** 거래 금액 `x₁..xₙ`으로 계산한다.

| Feature | 정의 | 용도 |
|---|---|---|
| `n` | 표본 수 | 자격 판정 |
| `spanDays` | 가장 오래된 표본 ~ 현재 (일) | 자격 판정 (하루에 몰린 10건을 baseline으로 쓰지 않으려고) |
| `max` | max(xᵢ) | R-AMT-001 |
| `p95` | 95 percentile | 알림 설명용, 향후 룰 |
| `medLn` | median(ln xᵢ) | R-AMT-002 |
| `madLn` | median(\|ln xᵢ − medLn\|) | R-AMT-002 |

**왜 로그 스케일인가**: 결제 금액은 오른쪽 꼬리가 긴 분포(log-normal에 가깝다)다. 원 단위로 평균/표준편차를 내면 고액 몇 건에 끌려가서 쓸 수가 없다.
**왜 median/MAD인가**: 평균/표준편차는 outlier에 민감하다. 이상값을 찾으려는 통계가 이상값에 오염되면 안 된다.

### 5.2 룰

모든 임계값은 detection-service `application.yml`의 `fds.rules.*`에서 받고, 바꾸려면 재배포한다 ([ADR-0017](../adr/0017-no-config-server.md)). 버전은 `fds.rules.version`(정수)이고, 임계값을 바꾸는 PR에서 **사람이 올린다**. detection-service는 대장 `rule_set`(§6.2)과 해시를 대조해, 값이 바뀌었는데 버전이 그대로면 그 룰셋을 거부한다 ([ADR-0012](../adr/0012-rule-set-version.md)).

**자격(Eligibility)**: `n ≥ N_MIN(10)` 그리고 `spanDays ≥ SPAN_MIN(7)` 이면 *개인 baseline 보유*로 본다.

| Rule ID | 조건 | 기본값 | 의미 |
|---|---|---|---|
| `R-AMT-001` MaxRatio | 자격 O ∧ `A ≥ k · max` ∧ `A ≥ FLOOR` | `k = 5.0`, `FLOOR = 300,000` | 평소 최대치의 k배 이상. FLOOR는 "5천 원 쓰던 사람이 3만 원" 같은 소액 오탐을 막는다 |
| `R-AMT-002` RobustZ | 자격 O ∧ `z ≥ Z_TH` ∧ `A ≥ FLOOR`<br/>`z = (ln A − medLn) / (1.4826 · max(madLn, MAD_EPS))` | `Z_TH = 3.5`, `MAD_EPS = 0.1` | 분포 대비 극단값 (modified z-score, Iglewicz–Hoaglin 3.5 기준). `MAD_EPS`는 정기결제처럼 금액이 같아 MAD=0인 경우의 0-나눗셈 방지 |
| `R-AMT-003` ColdStart | 자격 X ∧ `A ≥ COLD_FLOOR` | `COLD_FLOOR = 1,000,000` | baseline이 없는 신규 사용자의 고액 결제 |

### 5.3 심각도

| Severity | 조건 |
|---|---|
| `HIGH` | R-AMT-001 hit ∧ ratio(`A / max`) ≥ 10 ∧ R-AMT-002 hit |
| `MEDIUM` | R-AMT-001 hit 또는 R-AMT-002 hit (HIGH가 아닌 경우) |
| `LOW` | R-AMT-003만 hit |
| (알림 없음) | hit 없음 |

판정 함수는 **순수 함수**로 만든다: `evaluate(txn, profileSnapshot, ruleSet) → EvaluationModel`.
I/O가 없어서 property-based 테스트와 과거 데이터 replay를 할 수 있다.

### 5.4 계산 예시 (문제 정의의 케이스)

직장인 페르소나, 최근 90일 60건, 8,000원 ~ 100,000원, 중앙값 약 25,000원.

| 항목 | 값 |
|---|---|
| `max` | 100,000 |
| `medLn` | ln(25,000) ≈ 10.127 |
| `madLn` | 0.70 (가정) → scale = 1.4826 × 0.70 ≈ 1.038 |
| 거래 `A` | 1,000,000 → ln A ≈ 13.816 |
| ratio | 10.0 → R-AMT-001 hit (≥5, ≥FLOOR) |
| z | (13.816 − 10.127) / 1.038 ≈ **3.55** → R-AMT-002 hit (≥3.5) |
| 결과 | **HIGH** |

같은 사용자가 **400,000원**을 결제하면 ratio = 4.0이라 R-AMT-001 miss, z ≈ 2.67이라 R-AMT-002도 miss → 알림 없음.
이 경계가 맞는지는 M4 품질 리포트에서 시나리오별로 검증한다.

### 5.5 엣지 케이스

| 케이스 | 처리 |
|---|---|
| 같은 이벤트 중복 수신 | `processed` 집합으로 skip. 그래도 새면 `alertId`가 결정적이라 alert-service의 UNIQUE에서 막힌다 |
| 순서가 뒤바뀐 이벤트 (approvedAt < 프로필 최신 시각) | 현재 프로필로 평가하고, 윈도우 반영은 이벤트 시각 기준으로 한다. 지연 도착(`now − approvedAt > 24h`)은 평가만 하고 metric을 남긴다. 시뮬레이션 따라잡기 구간에서는 거의 모든 거래가 여기에 걸리지만 판정은 같다 ([SIM001 §2](SIM001-traffic-simulation.md#2-시뮬레이션-시계와-콜드스타트)) |
| KRW가 아닌 통화 | Phase 1은 평가하지 않는다 (`SKIPPED_UNSUPPORTED_CURRENCY`) + metric |
| 금액 ≤ 0 | 계약 위반 → DLT |
| 같은 사용자의 연속 이상 결제 | alert-service가 cooldown(10분) 안의 **같은 사용자 · 같은 대표 룰** 알림을 한 케이스로 병합한다. 알림(`alert` 행)은 각각 남긴다. 판정 규칙은 §6.3 |
| 정기결제 (금액이 매번 같음) | MAD → 0 이므로 `MAD_EPS` 하한을 적용한다 |

## 6. 데이터 설계

### 6.1 Redis (detection-service 소유)

Redis 접근은 **Redisson**으로만 하고 Lua 스크립트는 쓰지 않는다 ([ADR-0010](../adr/0010-redis-client.md)). 키에는 hash tag `{userId}`를 붙인다. 지금은 단일 노드지만, Redis Cluster로 옮겨도 원자 배치(`MULTI/EXEC`)가 같은 슬롯에서 성립하게 하려는 것이다. 키 이름은 [naming §6](../conventions/naming-convention.md#6-redis)을 따른다.

| Key | Type | 내용 | TTL |
|---|---|---|---|
| `fds:detection:profile:{u}:amounts` | ZSET | score = approvedAt(epoch ms), member = `txnId:amount` — baseline 포함 거래만 | 마지막 갱신 + 100d |
| `fds:detection:profile:{u}:pending` | HASH | txnId → `amount:approvedAt` (피드백 대기, 제외 거래). **사본이다. 정본은 `evaluation.baseline_state`** (ADR-0011) | 키 단위 30d, 쓸 때마다 연장 (정리용) |
| `fds:detection:profile:{u}:processed` | ZSET | score = 처리 시각, member = txnId — 멱등 체크 | 7d 지난 항목은 갱신 시 정리 |

- 갱신은 **Redisson `RBatch`(`IN_MEMORY_ATOMIC`) 1회**로 한다: ① 윈도우 밖 제거(`removeRangeByScore`) ② 정상이면 `amounts`, 이상이면 `pending`에 추가 ③ 상한 `MAX_SAMPLES=500` 초과분 제거(`removeRangeByRank(0, -501)`, 개수를 앱이 계산하지 않는다) ④ `processed` 마킹 ⑤ `processed`에서 보존 기간(7일)이 지난 항목 제거(`removeRangeByScore`).
- **배치에는 snapshot에 의존하지 않는 멱등 명령만 넣는다** ([ADR-0011](../adr/0011-commutative-profile-update.md)). 레이블 반영 경로(§8)가 다른 스레드에서 같은 사용자의 프로필을 동시에 바꿀 수 있고, 좀비 consumer가 같은 거래를 다시 처리할 수 있기 때문이다. 어떤 순서로 섞여도, 몇 번 반복돼도 결과가 같다.
- 배치는 원자적이지만 롤백되지 않는다 (`MULTI/EXEC`는 명령 오류 시 나머지를 되돌리지 않고, 타임아웃이면 실행 여부를 알 수 없다). 실패하면 배치 전체를 그대로 다시 보낸다.
- 통계(median/MAD/max)는 snapshot을 읽어 **애플리케이션에서** 계산한다. 표본이 500개 이하라 비용이 작고, 정확하고, 디버깅하기 쉽다.
- **용량 추정**: 사용자당 최대 500 × 약 40B ≈ 20KB. 봇 사용자 1만 명이면 최대 약 200MB. 사용자 수를 크게 늘릴 때는 고정 크기 log-bucket histogram으로 바꾸는 안을 검토한다 (ADR 후보).
- **Redis 유실 시 복구**: `evaluation` 테이블에서 최근 90일 정상 거래로 프로필을 재구성하는 배치를 둔다 (M5). 그래서 evaluation 기록이 *모든 거래*를 저장해야 한다.

### 6.2 PostgreSQL `fds_detection`

표·컬럼·제약 이름은 [naming-convention §4](../conventions/naming-convention.md#4-데이터베이스-postgresql)를 따른다.

```sql
CREATE TABLE evaluation (
  txn_id            VARCHAR(64)  NOT NULL,
  user_id           VARCHAR(64)  NOT NULL,
  amount            BIGINT       NOT NULL,
  currency          CHAR(3)      NOT NULL,
  approved_at       TIMESTAMPTZ  NOT NULL,
  evaluated_at      TIMESTAMPTZ  NOT NULL,
  decision          VARCHAR(32)  NOT NULL,   -- PASS | ALERT | SKIPPED_*
  severity          VARCHAR(32),             -- LOW | MEDIUM | HIGH (ALERT일 때만)
  hit_rules         JSONB        NOT NULL DEFAULT '[]'::jsonb,
  rule_set_version  INTEGER      NOT NULL,
  baseline_snapshot JSONB        NOT NULL,   -- n, spanDays, max, p95, medLn, madLn, ratio, z
  baseline_state    VARCHAR(32)  NOT NULL,   -- INCLUDED | PENDING | EXCLUDED
  created_at        TIMESTAMPTZ  NOT NULL DEFAULT now(),
  modified_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),

  -- 파티션 표는 PK에 파티션 키가 들어가야 한다. 같은 거래의 approved_at은 항상 같으므로 이 키로 멱등이 성립한다.
  PRIMARY KEY (txn_id, approved_at),
  CONSTRAINT chk_evaluation_amount_positive CHECK (amount > 0)
) PARTITION BY RANGE (approved_at);           -- 월 단위 파티션, 보존 13개월

CREATE INDEX idx_evaluation_user_approved_at ON evaluation (user_id, approved_at DESC);
CREATE INDEX idx_evaluation_txn_id ON evaluation (txn_id);   -- 레이블 반영 경로가 txn_id만으로 조회 (ADR-0011)
```

> **설계 수정 (2026-10-16)**: 초안은 `txn_id PRIMARY KEY` + `PARTITION BY RANGE (approved_at)`이었는데, PostgreSQL은 파티션 표의 PK·UNIQUE에 파티션 키가 없으면 **표 생성 자체를 거부**한다. 그래서 PK를 `(txn_id, approved_at)`로 바꿨다.
> upsert는 `ON CONFLICT (txn_id, approved_at)`로 한다. 월 파티션은 미리 만들어 둔다 (다음 달 파티션 생성 작업을 M5 운영 항목으로 둔다). 시뮬레이션은 90일 전부터 거래를 넣으므로 `T0 − 90일 − 1개월`부터 만든다. **DEFAULT 파티션은 두지 않는다** ([SIM001 §2](SIM001-traffic-simulation.md#2-시뮬레이션-시계와-콜드스타트)).

모든 거래를 남기는 이유는 세 가지다: ① 오탐/미탐 분석 ② 임계값을 바꿨을 때 과거 데이터로 replay ③ Redis 재구성.

```sql
-- 룰셋 버전 대장 (ADR-0012). replay 때 버전 → 임계값을 복원하고, 버전을 안 올린 임계값 변경을 막는다.
CREATE TABLE rule_set (
  id            BIGSERIAL    PRIMARY KEY,
  version       INTEGER      NOT NULL,
  params_hash   CHAR(64)     NOT NULL,     -- SHA-256(정규화한 fds.rules.*, version 제외)
  params        JSONB        NOT NULL,     -- 임계값 원본
  activated_at  TIMESTAMPTZ  NOT NULL,     -- 처음 적용한 시각
  created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),

  CONSTRAINT uq_rule_set_version UNIQUE (version)
);
```

### 6.3 PostgreSQL `fds_alert`

lab 규칙대로 모든 표는 `id BIGSERIAL`을 PK로 두고, 자연 키(`alert_id`, `case_id`)는 `UNIQUE`로 건다.

```sql
CREATE TABLE alert_case (
  id             BIGSERIAL    PRIMARY KEY,
  case_id        UUID         NOT NULL,
  user_id        VARCHAR(64)  NOT NULL,
  primary_rule_id VARCHAR(16) NOT NULL,     -- 병합 키 (대표 룰, §7.2)
  status         VARCHAR(32)  NOT NULL,     -- OPEN | CLOSED | AUTO_CLOSED
  label          VARCHAR(32),               -- FRAUD | LEGIT (CLOSED일 때만)
  severity       VARCHAR(32)  NOT NULL,     -- 병합된 알림 중 최대
  opened_at      TIMESTAMPTZ  NOT NULL,
  last_alert_at  TIMESTAMPTZ  NOT NULL,
  labeled_at     TIMESTAMPTZ,
  labeled_by     VARCHAR(64),
  version        BIGINT       NOT NULL DEFAULT 0,   -- optimistic lock
  created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
  modified_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),

  CONSTRAINT uq_alert_case_case_id UNIQUE (case_id),
  CONSTRAINT chk_alert_case_label_when_closed CHECK ((status = 'CLOSED') = (label IS NOT NULL))
);
CREATE INDEX idx_alert_case_user_status ON alert_case (user_id, status);
CREATE INDEX idx_alert_case_user_primary_rule_last_alert_at ON alert_case (user_id, primary_rule_id, last_alert_at DESC);

CREATE TABLE alert (
  id          BIGSERIAL    PRIMARY KEY,
  alert_id    UUID         NOT NULL,      -- 멱등 키 (결정적, UUIDv5)
  case_id     UUID         NOT NULL,
  txn_id      VARCHAR(64)  NOT NULL,
  payload     JSONB        NOT NULL,
  created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),

  CONSTRAINT uq_alert_alert_id UNIQUE (alert_id),
  CONSTRAINT fk_alert_alert_case FOREIGN KEY (case_id) REFERENCES alert_case (case_id)
);
CREATE INDEX idx_alert_case_id ON alert (case_id);

CREATE TABLE notification_outbox (
  id           BIGSERIAL    PRIMARY KEY,
  case_id      UUID         NOT NULL,
  channel      VARCHAR(32)  NOT NULL,     -- adapter 식별자
  payload      JSONB        NOT NULL,
  status       VARCHAR(32)  NOT NULL,     -- PENDING | SENT | FAILED
  attempts     INTEGER      NOT NULL DEFAULT 0,
  next_try_at  TIMESTAMPTZ  NOT NULL,
  created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
  modified_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_notification_outbox_status_next_try_at ON notification_outbox (status, next_try_at);

-- DB 변경과 함께 나가야 하는 Kafka 이벤트 (현재는 fds.alert-case.labeled.v1)
CREATE TABLE event_outbox (
  id           BIGSERIAL    PRIMARY KEY,
  topic        VARCHAR(128) NOT NULL,
  message_key  VARCHAR(64)  NOT NULL,     -- 파티션 키 (userId)
  payload      JSONB        NOT NULL,     -- envelope 전체 (eventId 포함)
  status       VARCHAR(32)  NOT NULL,     -- PENDING | SENT | FAILED
  attempts     INTEGER      NOT NULL DEFAULT 0,
  next_try_at  TIMESTAMPTZ  NOT NULL,
  created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
  modified_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_event_outbox_status_id ON event_outbox (status, id);
```

**케이스 병합 (cooldown) 판정 — Redis 없이 DB로 한다 (2026-10-18 결정)**

- 병합 키는 `(user_id, primary_rule_id)`다. 알림 하나는 대표 룰 하나의 케이스에만 들어간다.
- 같은 키의 `status = OPEN`이고 `last_alert_at ≥ approvedAt − cooldown` 인 케이스가 있으면 그 케이스에 붙이고 `last_alert_at`, `severity`(최대값)를 갱신한다. 없으면 새 케이스를 연다.
- 기준 시각은 처리 시각이 아니라 알림의 `approvedAt`이다. 재처리해도 같은 결과가 나와야 한다.
- 조회와 insert/update는 알림 저장과 같은 `TransactionPort.write { }` 안에서 한다. `fds.alert.raised.v1`의 key가 `userId`라 같은 사용자의 알림은 한 consumer가 직렬로 처리하므로 케이스가 이중으로 열리지 않는다.
- cooldown 길이는 `fds.alert.cooldown-minutes`(기본 10)로 받는다.

> **설계 수정 (2026-10-16)**: 케이스 상태와 레이블을 분리했다. 초안의 `status = CONFIRMED_FRAUD | LEGIT`는 "닫혔는가"와 "정답이 무엇인가"를 한 컬럼에 섞어서, 용어집의 레이블(`FRAUD`/`LEGIT`)과 이름이 어긋났다.

## 7. 이벤트 계약

공통 envelope는 [overview §6](../architecture/overview.md#6-메시징-규약)을 따른다.

### 7.1 `payment.transaction.authorized.v1` (producer: fake-pg, key: userId)
```json
{
  "txnId": "pg_01J…", "userId": "u_000123", "cardMasked": "****-****-****-1234",
  "merchantId": "m_0042", "mcc": "5732", "amount": 1000000, "currency": "KRW",
  "channel": "ONLINE", "country": "KR", "approvedAt": "2026-10-16T05:12:33.120Z"
}
```

### 7.2 `fds.alert.raised.v1` (producer: detection-service, key: userId)
```json
{
  "alertId": "uuidv5(txnId + ruleSetVersion)", "txnId": "pg_01J…", "userId": "u_000123",
  "severity": "HIGH", "hitRules": ["R-AMT-001", "R-AMT-002"], "primaryRuleId": "R-AMT-001", "ruleSetVersion": 3,
  "amount": 1000000, "currency": "KRW", "approvedAt": "…",
  "baseline": { "n": 60, "spanDays": 88, "max": 100000, "p95": 92000,
                "medLn": 10.127, "madLn": 0.70, "ratio": 10.0, "z": 3.55 },
  "detectedAt": "…"
}
```
`primaryRuleId`(대표 룰)는 `hitRules` 중 **룰 우선순위가 가장 높은 것** 하나다. 우선순위는 `R-AMT-001 > R-AMT-002 > R-AMT-003`이고 detection-service의 룰셋이 정한다 (alert-service가 룰 ID의 의미를 알지 않게 하려는 것). alert-service는 이 값을 케이스 병합 키로만 쓴다.

`alertId`를 결정적으로 만드는 이유: detection-service가 재처리하면 같은 알림이 다시 발행될 수 있다(§8). 이 중복을 alert-service가 UNIQUE 제약 하나로 흡수한다.

### 7.3 `fds.alert-case.labeled.v1` (producer: alert-service, key: userId)
`{ "caseId", "userId", "txnIds": [...], "label": "FRAUD | LEGIT", "labeledBy", "labeledAt" }`

발행은 **outbox**로 한다. 레이블 저장(`alert_case` 갱신)과 `event_outbox` insert를 한 트랜잭션에 넣고, relay가 `id` 순서로 발행한 뒤(ack 대기) `SENT`로 바꾼다. relay가 발행 후 `SENT` 갱신 전에 죽으면 같은 이벤트가 다시 나갈 수 있으므로 detection의 소비는 멱등이어야 한다 (eventId 기준). detection 쪽 반영 방식은 §8 "레이블 반영 경로".

### 7.4 `sim.ground-truth.recorded.v1` (producer: traffic-bot, key: userId)
`{ "runId", "phase": "CATCH_UP | REALTIME", "txnId", "scenario": "SPIKE_10X | NORMAL | DRIFT | COLD_LARGE | LEGIT_BIG_PURCHASE", "expectedAnomaly": true }`
`NORMAL`을 포함한 모든 거래에 대해 발행한다. FDS 서비스는 **이 토픽을 절대 구독하지 않는다** (정답 유출 방지). 품질 리포트 모듈 `simulation/quality-report`만 읽는다 ([SIM001 §7](SIM001-traffic-simulation.md#7-품질-리포트)).

## 8. 신뢰성: 장애 지점별 동작 (detection-service)

처리 순서: ① 멱등 체크 → ② 평가 → ③ evaluation insert → ④ 알림 발행(ack 대기) → ⑤ Redis 원자 배치 갱신(Redisson) + processed → ⑥ offset commit

| 실패 지점 | 결과 | 안전한 이유 |
|---|---|---|
| ③ 전 | 재소비 → 처음부터 | 부수효과 없음 |
| ③ 후 ④ 전 | 재소비 → evaluation upsert, 재평가 | PK `(txn_id, approved_at)`, `ON CONFLICT DO UPDATE` |
| ④ 후 ⑤ 전 | 재소비 → 프로필 그대로 → **같은 판정** → 같은 alertId 재발행 | alert-service UNIQUE로 흡수 |
| ⑤ 후 ⑥ 전 | 재소비 → processed hit → skip | 알림은 이미 ④에서 나감 |

핵심 불변식: **프로필 갱신(⑤)은 알림 발행(④)이 확정된 뒤에만 한다.** 순서가 바뀌면 "프로필은 반영됐는데 알림은 유실"되는 구간이 생긴다.

ruleSetVersion이 재처리 중간에 바뀌는 경우: alertId가 달라져 중복 알림이 생길 수 있다. 드물고 운영자가 인지할 수 있는 수준이라 허용한다.

**레이블 반영 경로** (`fds.alert-case.labeled.v1`, [ADR-0011](../adr/0011-commutative-profile-update.md)): `txnIds`의 거래마다

| 단계 | 조건 | 동작 |
|---|---|---|
| 1 | `evaluation` 행이 없다 | 거래 평가가 ③ 전 → 재시도 가능 예외 (DLT 아님) |
| 2 | `baseline_state ≠ PENDING` | 이미 반영됨 → skip |
| 3 | `PENDING`인데 `processed`에 없다 | 거래 평가가 ⑤ 전 → 재시도 가능 예외. 지금 반영하면 뒤이은 pending.put이 거래를 pending에 되돌린다 |
| 4 | `PENDING` + `processed`에 있음 | Redis 배치: `pending.remove` + (LEGIT) `amounts.add` + rank 트림. 금액·`approvedAt`은 evaluation에서 읽는다 |
| 5 | 4 성공 후 | `baseline_state`를 `INCLUDED`/`EXCLUDED`로 (`WHERE baseline_state = 'PENDING'`) |
| 6 | 모든 txnId 완료 | offset ack |

Redis(4)를 DB(5)보다 먼저 한다. 반대면 5 직후 장애 시 재처리가 2에서 skip해 Redis에 반영되지 않는다. 재시도가 길어지면 거래 평가 경로와 같은 규칙으로 pause한다.

**alert-service**: `alert` insert + 케이스 병합 판정(DB 조회, §6.3) + `alert_case` upsert + `notification_outbox` insert를 **한 DB 트랜잭션**(`TransactionPort.write { }`)으로 처리한 뒤 offset을 커밋한다. 운영자 레이블도 `alert_case` 갱신 + `event_outbox` insert를 한 트랜잭션으로 한다 (§7.3). 발송은 outbox relay가 따로 한다. 그래서 Slack이 죽어도 consumer는 막히지 않고, 발송은 재시도된다 (지수 백오프, 최대 attempts 후 FAILED + metric).

## 9. 품질 측정 (봇 ground truth)

| 시나리오 | 봇 동작 | 기대 결과 |
|---|---|---|
| `NORMAL` | 페르소나 분포(log-normal)대로 결제 | 알림 없음 |
| `SPIKE_10X` | 평소 max의 8~15배 1건 | MEDIUM/HIGH |
| `DRIFT` | 4주 동안 매주 +10% | 알림 없음 (정의상 정상) |
| `COLD_LARGE` | 가입 직후 100만 원 이상 | LOW |
| `LEGIT_BIG_PURCHASE` | 고액 소비 페르소나의 100만 원 | 알림 없음 (오탐 측정용) |

리포트(M4): 시나리오별 **precision, recall, 탐지 지연 p50/p99**, 룰별 기여도. 임계값을 바꿀 때는 이 리포트의 before/after를 PR에 첨부하는 것을 규칙으로 한다.

봇은 가상 시계를 90일 전에서 출발시켜 현재를 따라잡는다 ([SIM001 §2](SIM001-traffic-simulation.md#2-시뮬레이션-시계와-콜드스타트)). 같은 seed면 따라잡기 구간의 판정이 실행마다 같으므로, **품질 리포트의 기준 구간은 따라잡기 구간**이다. 탐지 지연은 실시간 구간에서만 잰다.

## 10. 비기능 요구사항

| 항목 | 목표 | 측정 |
|---|---|---|
| 처리량 | 지속 100 TPS, 버스트 500 TPS (1분) | 봇 rate 제어 + consumer lag |
| 평가 지연 | `approvedAt` → alert 발행 p99 < 500ms (lag 없을 때, 시뮬레이션 실시간 구간에서만) | detectedAt − approvedAt histogram |
| 알림 지연 | alert 발행 → notify 성공 p99 < 5s | outbox SENT 시각 |
| 정확도 | SPIKE_10X recall ≥ 0.95, NORMAL 오탐률 ≤ 0.5% | §9 리포트 |
| 내구성 | 처리 완료 전 offset 미커밋 → 유실 0 | 장애 주입 테스트 (Redis/Kafka 재시작) |

## 11. 테스트 전략

| 레벨 | 대상 | 도구 |
|---|---|---|
| Domain | `evaluate()` 경계값, 엣지 케이스, 불변식(금액이 커지면 심각도가 떨어지지 않음) | Kotest + property-based |
| Application | UseCase 처리 순서 (④가 ⑤보다 먼저인지) — port fake로 검증 | MockK / in-memory fake |
| Adapter | Exposed 표 왕복(`<Agg>TableTest`) / Redisson 원자 배치(중간 실패 시 미반영), Kafka 직렬화 | embedded-postgres / Testcontainers |
| Integration | §5.5 소비자 견고성: 같은 envelope 중복 수신 → 알림 1건, 사용자 내 `approvedAt` 역순 레코드 → 같은 판정. 레코드를 토픽에 직접 넣는다 (fake-pg 장애 주입 대체, SIM001 §6.2) | Testcontainers (Kafka · Redis) + embedded-postgres |
| Contract | 이벤트 JSON 스키마 하위 호환성 | `libs/contracts` 스냅샷 테스트 |
| Architecture | domain → Spring 의존 금지, adapter 방향 | Konsist |
| E2E | 봇 시나리오 → 알림 | 홈서버 스테이징 + §9 리포트 |

## 12. 남은 결정 / 리스크

| # | 항목 | 상태 |
|---|---|---|
| 1 | 알림 adapter (Slack / Discord / ...) | 미정. Port + Logging adapter로 시작 |
| 2 | ~~동기 호출 클라이언트~~ | 결정됨: OpenFeign 미사용 ([ADR-0003](../adr/0003-sync-inter-service-client.md)) |
| 3 | ~~이벤트 직렬화~~ | 결정됨: String + JSON envelope ([ADR-0007](../adr/0007-event-schema-format.md)) |
| 4 | Pending 거래 자동 승격 정책 | M5 |
| 5 | 임계값(k, Z_TH, FLOOR) 초기값의 타당성 | M4 리포트로 보정 |
| 6 | ~~Pinpoint 첫 연동~~ (2026-11-07) Pinpoint 대신 Micrometer Tracing + Tempo ([ADR-0018](../adr/0018-grafana-observability.md)). coroutine · Kafka trace 연속성 | M0 스파이크 S1 · S5에서 확인 |
| 7 | ~~케이스 병합 키~~ | 결정됨 (2026-10-18): 사용자 + 대표 룰(`primaryRuleId`), cooldown은 DB로 판정 (§6.3, §7.2) |
| 8 | ~~레이블 반영과 거래 평가의 동시 갱신~~ | 결정됨 (2026-10-18): snapshot 비의존 멱등 명령 + 레이블 경로 순서 규칙 ([ADR-0011](../adr/0011-commutative-profile-update.md)) |
| 9 | ~~pending TTL 만료 뒤의 LEGIT 레이블~~ | 결정됨 (2026-10-18): pending의 정본은 evaluation. Redis TTL은 정리용 ([ADR-0011](../adr/0011-commutative-profile-update.md)) |
| 10 | ~~ruleSetVersion 증가 방식~~ | 결정됨 (2026-10-18): `fds.rules.version`을 사람이 올리고 `rule_set` 대장이 해시로 검증 ([ADR-0012](../adr/0012-rule-set-version.md)) |
| 11 | ~~시뮬레이션 콜드스타트~~ | 결정됨 (2026-10-18): 봇 가상 시계가 `T0 − 90일`에서 출발해 현재를 따라잡고 실시간으로 전환 ([SIM001 §2](SIM001-traffic-simulation.md#2-시뮬레이션-시계와-콜드스타트)) |
| 12 | ~~품질 리포트 위치~~ | 결정됨 (2026-10-18): 일회성 CLI 모듈 `simulation/quality-report`가 정답 토픽과 `fds.alert.raised.v1`을 읽어 채점 ([SIM001 §7](SIM001-traffic-simulation.md#7-품질-리포트)). 실행 간 초기화: 품질 실행은 로컬 compose `down -v`, 홈서버는 보조 스크립트 |
