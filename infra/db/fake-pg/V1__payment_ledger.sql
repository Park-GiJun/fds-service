-- fds_fakepg: 결제 원장 (SIM001 §6.1). 사람이 적용한다 (ADR-0006). 앱은 fds_app 으로 접속한다.
--
-- append-only 다. UPDATE · DELETE 하지 않고 상태가 바뀔 때마다 기록을 추가한다.
--   AUTHORIZED : 승인 판정, txn_id 발급 (발행 ack 전)
--   DECLINED   : 거절 판정, 이벤트 없음
--   PUBLISHED  : 발행 ack 받음
-- 같은 Idempotency-Key 로 다시 오면 원장의 txn_id 를 돌려준다. AUTHORIZED 만 있으면(발행 중 실패) 그 txn_id 로 다시 발행한다.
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
