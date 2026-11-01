use chrono::{DateTime, Utc};
use thiserror::Error;

#[derive(Debug, Error, PartialEq, Eq)]
pub enum DomainError {
    #[error("잘못된 결제 요청: {0}")]
    InvalidPayment(String),
    #[error("simulatedApprovedAt 은 현재보다 미래일 수 없다: {at} > {now}")]
    ApprovedAtInFuture {
        at: DateTime<Utc>,
        now: DateTime<Utc>,
    },
    #[error("같은 Idempotency-Key 에 다른 결제 내용이 왔다")]
    IdempotencyKeyMismatch,
    #[error("알 수 없는 원장 기록 종류: {0}")]
    UnknownEntryType(String),
}
