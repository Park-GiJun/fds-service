use std::str::FromStr;

use chrono::{DateTime, Utc};
use sim_contracts::vo::{TxnId, UserId};
use uuid::Uuid;

use crate::error::DomainError;
use crate::payment::PaymentModel;

const AUTHORIZED: &str = "AUTHORIZED";
const PUBLISHED: &str = "PUBLISHED";

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub enum EntryType {
    Authorized,
    Published,
}

impl EntryType {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Authorized => AUTHORIZED,
            Self::Published => PUBLISHED,
        }
    }
}

impl FromStr for EntryType {
    type Err = DomainError;

    fn from_str(value: &str) -> Result<Self, Self::Err> {
        match value {
            AUTHORIZED => Ok(Self::Authorized),
            PUBLISHED => Ok(Self::Published),
            other => Err(DomainError::UnknownEntryType(other.to_owned())),
        }
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct LedgerEntry {
    pub idempotency_key: Uuid,
    pub entry_type: EntryType,
    pub txn_id: TxnId,
    pub user_id: UserId,
    pub amount: i64,
    pub currency: String,
    pub approved_at: DateTime<Utc>,
}

impl LedgerEntry {
    pub fn of(
        idempotency_key: Uuid,
        entry_type: EntryType,
        payment: &PaymentModel,
        txn_id: TxnId,
        approved_at: DateTime<Utc>,
    ) -> Self {
        Self {
            idempotency_key,
            entry_type,
            txn_id,
            user_id: payment.user_id().clone(),
            amount: payment.amount(),
            currency: payment.currency().to_owned(),
            approved_at,
        }
    }

    fn is_same_payment(&self, payment: &PaymentModel) -> bool {
        &self.user_id == payment.user_id()
            && self.amount == payment.amount()
            && self.currency == payment.currency()
    }
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub enum LedgerState {
    Empty,
    Authorized {
        txn_id: TxnId,
        approved_at: DateTime<Utc>,
    },
    Published {
        txn_id: TxnId,
        approved_at: DateTime<Utc>,
    },
}

impl LedgerState {
    pub fn of(entries: &[LedgerEntry], payment: &PaymentModel) -> Result<Self, DomainError> {
        if entries.iter().any(|entry| !entry.is_same_payment(payment)) {
            return Err(DomainError::IdempotencyKeyMismatch);
        }
        let find = |entry_type| entries.iter().find(|entry| entry.entry_type == entry_type);
        if let Some(entry) = find(EntryType::Published) {
            return Ok(Self::Published {
                txn_id: entry.txn_id.clone(),
                approved_at: entry.approved_at,
            });
        }
        if let Some(entry) = find(EntryType::Authorized) {
            return Ok(Self::Authorized {
                txn_id: entry.txn_id.clone(),
                approved_at: entry.approved_at,
            });
        }
        Ok(Self::Empty)
    }
}
