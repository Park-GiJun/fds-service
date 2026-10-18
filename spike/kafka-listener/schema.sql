-- S3 스파이크 기록 표 (로컬 compose 전용, fds_spike database). 처리한 레코드를 처리 순서대로 남긴다.
CREATE TABLE spike_event (
  id            BIGSERIAL    PRIMARY KEY,           -- 처리(커밋) 순서
  mode          VARCHAR(32)  NOT NULL,              -- suspend | blocking
  record_key    VARCHAR(16)  NOT NULL,
  seq           INTEGER      NOT NULL,              -- 키 안에서 보낸 순서 1..50
  partition_no  INTEGER      NOT NULL,
  record_offset BIGINT       NOT NULL,
  thread_name   VARCHAR(128) NOT NULL,
  started_at    TIMESTAMPTZ  NOT NULL,              -- 리스너가 레코드를 받은 시각
  finished_at   TIMESTAMPTZ  NOT NULL DEFAULT clock_timestamp()
);
