-- fds_fakepg: 결제 요청 멱등 기록 (SIM001 §6.1). 사람이 적용한다 (ADR-0006). 앱은 fds_app 으로 접속한다.
--
-- 같은 Idempotency-Key 로 다시 오면 같은 txn_id 를 돌려준다. 이벤트 발행 ack 를 받기 전에는 PENDING 이고,
-- 발행 중 실패했다가 재시도하면 PENDING 행의 txn_id 를 재사용한다.
CREATE TABLE payment (
  id               BIGSERIAL    PRIMARY KEY,
  idempotency_key  UUID         NOT NULL,
  txn_id           VARCHAR(64)  NOT NULL,
  user_id          VARCHAR(64)  NOT NULL,
  amount           BIGINT       NOT NULL,
  currency         CHAR(3)      NOT NULL,
  approved_at      TIMESTAMPTZ,              -- 승인일 때만
  status           VARCHAR(32)  NOT NULL,    -- PENDING | PUBLISHED | DECLINED
  created_at       TIMESTAMPTZ  NOT NULL DEFAULT now(),
  modified_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),

  CONSTRAINT uq_payment_idempotency_key UNIQUE (idempotency_key),
  CONSTRAINT uq_payment_txn_id UNIQUE (txn_id),
  CONSTRAINT chk_payment_amount_positive CHECK (amount > 0)
);
