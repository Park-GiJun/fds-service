use serde::{Deserialize, Serialize};
use thiserror::Error;

#[derive(Debug, Clone, Copy, PartialEq, Eq, PartialOrd, Ord, Hash, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum Scenario {
    Normal,
    #[serde(rename = "SPIKE_10X")]
    Spike10x,
    Drift,
    ColdLarge,
    LegitBigPurchase,
}

impl Scenario {
    pub fn is_expected_anomaly(self) -> bool {
        matches!(self, Self::Spike10x | Self::ColdLarge)
    }
}

#[derive(Debug, Clone, Copy, PartialEq, Eq, Serialize, Deserialize)]
#[serde(rename_all = "SCREAMING_SNAKE_CASE")]
pub enum SimulationPhase {
    CatchUp,
    Realtime,
}

#[derive(Debug, Error, PartialEq, Eq)]
#[error("userId 는 비어 있을 수 없다")]
pub struct BlankUserId;

#[derive(Debug, Clone, PartialEq, Eq, Hash)]
pub struct UserId(String);

impl UserId {
    pub fn new(value: impl Into<String>) -> Result<Self, BlankUserId> {
        let value = value.into();
        if value.trim().is_empty() {
            return Err(BlankUserId);
        }
        Ok(Self(value))
    }

    pub fn as_str(&self) -> &str {
        &self.0
    }
}

#[derive(Debug, Error, PartialEq, Eq)]
#[error("txnId 는 비어 있을 수 없다")]
pub struct BlankTxnId;

#[derive(Debug, Clone, PartialEq, Eq, Hash)]
pub struct TxnId(String);

impl TxnId {
    pub fn new(value: impl Into<String>) -> Result<Self, BlankTxnId> {
        let value = value.into();
        if value.trim().is_empty() {
            return Err(BlankTxnId);
        }
        Ok(Self(value))
    }

    pub fn as_str(&self) -> &str {
        &self.0
    }
}
