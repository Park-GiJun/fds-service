use std::collections::BTreeMap;

use chrono::{DateTime, Utc};
use serde::{Deserialize, Serialize};

use crate::vo::Scenario;

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct RunStartedV1 {
    pub run_id: String,
    pub seed: i64,
    pub t0: DateTime<Utc>,
    pub catch_up_days: u32,
    pub catch_up_tps: u32,
    pub user_count: u32,
    pub new_user_percent: u32,
    pub eligibility: EligibilitySpecV1,
    pub personas: Vec<PersonaSpecV1>,
    pub scenario_quantities: BTreeMap<Scenario, u32>,
    pub started_at: DateTime<Utc>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct EligibilitySpecV1 {
    pub min_count: u32,
    pub min_span_days: u32,
    pub window_days: u32,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PersonaSpecV1 {
    pub persona: String,
    pub ratio_percent: u32,
    pub median_krw: i64,
    pub sigma: f64,
    pub daily_rate: f64,
    pub fixed_amounts_krw: Vec<i64>,
}

#[derive(Debug, Clone, PartialEq, Serialize, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct TransactionAuthorizedV1 {
    pub txn_id: String,
    pub user_id: String,
    pub card_masked: String,
    pub merchant_id: String,
    pub mcc: String,
    pub amount: i64,
    pub currency: String,
    pub channel: String,
    pub country: String,
    pub approved_at: DateTime<Utc>,
}
