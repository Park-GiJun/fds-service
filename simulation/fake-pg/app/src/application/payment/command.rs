use chrono::{DateTime, Utc};
use fake_pg_domain::error::DomainError;
use fake_pg_domain::payment::PaymentModel;
use sim_contracts::vo::TxnId;
use thiserror::Error;
use uuid::Uuid;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct AuthorizePaymentCommand {
    pub idempotency_key: Uuid,
    pub payment: PaymentModel,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct AuthorizePaymentResult {
    pub txn_id: TxnId,
    pub approved_at: DateTime<Utc>,
}

#[derive(Debug, Error, PartialEq, Eq)]
pub enum AuthorizePaymentError {
    #[error(transparent)]
    Domain(#[from] DomainError),
    #[error("결제를 처리할 수 없다: {0}")]
    Unavailable(String),
}
