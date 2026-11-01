use chrono::{DateTime, Utc};
use fake_pg_domain::payment::LedgerEntry;
use sim_contracts::vo::{TxnId, UserId};
use sqlx::postgres::PgRow;
use sqlx::{PgPool, Row};
use thiserror::Error;
use uuid::Uuid;

const FIND_ENTRIES: &str = "SELECT entry_type, txn_id, user_id, amount, currency, approved_at \
     FROM payment_ledger WHERE idempotency_key = $1 ORDER BY id";
const APPEND_ENTRY: &str = "INSERT INTO payment_ledger \
     (idempotency_key, entry_type, txn_id, user_id, amount, currency, approved_at) \
     VALUES ($1, $2, $3, $4, $5, $6, $7)";

#[derive(Debug, Error, PartialEq, Eq)]
pub enum LedgerError {
    #[error("원장 기록이 UNIQUE 제약에 걸렸다")]
    Duplicate,
    #[error("원장에 접근할 수 없다: {0}")]
    Unavailable(String),
}

#[derive(Debug, Clone)]
pub struct PaymentLedgerDb {
    pool: PgPool,
}

impl PaymentLedgerDb {
    pub fn new(pool: PgPool) -> Self {
        Self { pool }
    }

    pub async fn find_entries(
        &self,
        idempotency_key: Uuid,
    ) -> Result<Vec<LedgerEntry>, LedgerError> {
        let rows = sqlx::query(FIND_ENTRIES)
            .bind(idempotency_key)
            .fetch_all(&self.pool)
            .await
            .map_err(unavailable)?;
        rows.iter()
            .map(|row| to_entry(idempotency_key, row))
            .collect()
    }

    pub async fn append(&self, entry: &LedgerEntry) -> Result<(), LedgerError> {
        let result = sqlx::query(APPEND_ENTRY)
            .bind(entry.idempotency_key)
            .bind(entry.entry_type.as_str())
            .bind(entry.txn_id.as_str())
            .bind(entry.user_id.as_str())
            .bind(entry.amount)
            .bind(entry.currency.as_str())
            .bind(entry.approved_at)
            .execute(&self.pool)
            .await;
        match result {
            Ok(_) => Ok(()),
            Err(sqlx::Error::Database(cause)) if cause.is_unique_violation() => {
                Err(LedgerError::Duplicate)
            }
            Err(cause) => Err(unavailable(cause)),
        }
    }
}

fn to_entry(idempotency_key: Uuid, row: &PgRow) -> Result<LedgerEntry, LedgerError> {
    let entry_type: String = row.try_get("entry_type").map_err(unavailable)?;
    let txn_id: String = row.try_get("txn_id").map_err(unavailable)?;
    let user_id: String = row.try_get("user_id").map_err(unavailable)?;
    let approved_at: DateTime<Utc> = row.try_get("approved_at").map_err(unavailable)?;
    Ok(LedgerEntry {
        idempotency_key,
        entry_type: entry_type.parse().map_err(unavailable)?,
        txn_id: TxnId::new(txn_id).map_err(unavailable)?,
        user_id: UserId::new(user_id).map_err(unavailable)?,
        amount: row.try_get("amount").map_err(unavailable)?,
        currency: row.try_get("currency").map_err(unavailable)?,
        approved_at,
    })
}

fn unavailable(cause: impl std::error::Error) -> LedgerError {
    LedgerError::Unavailable(cause.to_string())
}
