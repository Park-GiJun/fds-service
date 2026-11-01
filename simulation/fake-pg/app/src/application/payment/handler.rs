use chrono::{DateTime, Utc};
use fake_pg_domain::error::DomainError;
use fake_pg_domain::payment::{EntryType, LedgerEntry, LedgerState, new_txn_id};
use sim_contracts::vo::TxnId;
use uuid::Uuid;

use crate::application::payment::command::{
    AuthorizePaymentCommand, AuthorizePaymentError, AuthorizePaymentResult,
};
use crate::infrastructure::db::payment_ledger::{LedgerError, PaymentLedgerDb};
use crate::infrastructure::kafka::payment_event_publisher::PaymentEventPublisher;

const MAX_ATTEMPTS: u32 = 3;

enum AttemptError {
    Duplicate,
    Failed(AuthorizePaymentError),
}

impl From<LedgerError> for AttemptError {
    fn from(cause: LedgerError) -> Self {
        match cause {
            LedgerError::Duplicate => Self::Duplicate,
            LedgerError::Unavailable(_) => {
                Self::Failed(AuthorizePaymentError::Unavailable(cause.to_string()))
            }
        }
    }
}

impl From<DomainError> for AttemptError {
    fn from(cause: DomainError) -> Self {
        Self::Failed(cause.into())
    }
}

#[derive(Clone)]
pub struct PaymentCommandHandler {
    ledger: PaymentLedgerDb,
    publisher: PaymentEventPublisher,
}

impl PaymentCommandHandler {
    pub fn new(ledger: PaymentLedgerDb, publisher: PaymentEventPublisher) -> Self {
        Self { ledger, publisher }
    }

    pub async fn authorize_payment(
        &self,
        command: &AuthorizePaymentCommand,
    ) -> Result<AuthorizePaymentResult, AuthorizePaymentError> {
        for _ in 0..MAX_ATTEMPTS {
            match self.attempt(command).await {
                Ok(result) => return Ok(result),
                Err(AttemptError::Duplicate) => {}
                Err(AttemptError::Failed(cause)) => return Err(cause),
            }
        }
        Err(AuthorizePaymentError::Unavailable(format!(
            "원장 중복 재시도 {MAX_ATTEMPTS}회를 넘었다"
        )))
    }

    async fn attempt(
        &self,
        command: &AuthorizePaymentCommand,
    ) -> Result<AuthorizePaymentResult, AttemptError> {
        let entries = self.ledger.find_entries(command.idempotency_key).await?;
        match LedgerState::of(&entries, &command.payment)? {
            LedgerState::Published {
                txn_id,
                approved_at,
            } => Ok(AuthorizePaymentResult {
                txn_id,
                approved_at,
            }),
            LedgerState::Authorized {
                txn_id,
                approved_at,
            } => self.publish_and_record(command, txn_id, approved_at).await,
            LedgerState::Empty => {
                let (txn_id, approved_at) = self.authorize(command).await?;
                self.publish_and_record(command, txn_id, approved_at).await
            }
        }
    }

    async fn authorize(
        &self,
        command: &AuthorizePaymentCommand,
    ) -> Result<(TxnId, DateTime<Utc>), AttemptError> {
        let now = Utc::now();
        let approved_at = command.payment.decide_approved_at(now)?;
        let millis = u64::try_from(now.timestamp_millis()).unwrap_or(0);
        let txn_id = new_txn_id(millis, Uuid::new_v4().as_u128());
        self.append(command, EntryType::Authorized, &txn_id, approved_at)
            .await?;
        Ok((txn_id, approved_at))
    }

    async fn publish_and_record(
        &self,
        command: &AuthorizePaymentCommand,
        txn_id: TxnId,
        approved_at: DateTime<Utc>,
    ) -> Result<AuthorizePaymentResult, AttemptError> {
        let event = command.payment.to_event(&txn_id, approved_at);
        self.publisher.publish(&event).await.map_err(|cause| {
            AttemptError::Failed(AuthorizePaymentError::Unavailable(cause.to_string()))
        })?;
        self.append(command, EntryType::Published, &txn_id, approved_at)
            .await?;
        Ok(AuthorizePaymentResult {
            txn_id,
            approved_at,
        })
    }

    async fn append(
        &self,
        command: &AuthorizePaymentCommand,
        entry_type: EntryType,
        txn_id: &TxnId,
        approved_at: DateTime<Utc>,
    ) -> Result<(), LedgerError> {
        let entry = LedgerEntry::of(
            command.idempotency_key,
            entry_type,
            &command.payment,
            txn_id.clone(),
            approved_at,
        );
        self.ledger.append(&entry).await
    }
}
