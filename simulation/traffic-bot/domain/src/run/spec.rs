use std::collections::BTreeMap;

use chrono::{DateTime, Utc};
use sim_contracts::message::RunStartedV1;
use sim_contracts::vo::Scenario;
use uuid::Uuid;

use crate::persona::PersonaSpecModel;
use crate::user::EligibilityRule;

#[derive(Debug, Clone, PartialEq)]
pub struct RunSpecModel {
    pub run_id: Uuid,
    pub seed: i64,
    pub t0: DateTime<Utc>,
    pub started_at: DateTime<Utc>,
    pub catch_up_days: u32,
    pub catch_up_tps: u32,
    pub user_count: u32,
    pub new_user_percent: u32,
    pub personas: Vec<PersonaSpecModel>,
    pub scenario_quantities: BTreeMap<Scenario, u32>,
    pub eligibility: EligibilityRule,
}

impl RunSpecModel {
    pub fn to_run_started_v1(&self) -> RunStartedV1 {
        RunStartedV1 {
            run_id: self.run_id.to_string(),
            seed: self.seed,
            t0: self.t0,
            catch_up_days: self.catch_up_days,
            catch_up_tps: self.catch_up_tps,
            user_count: self.user_count,
            new_user_percent: self.new_user_percent,
            eligibility: self.eligibility.to_spec_v1(),
            personas: self
                .personas
                .iter()
                .map(PersonaSpecModel::to_spec_v1)
                .collect(),
            scenario_quantities: self.scenario_quantities.clone(),
            started_at: self.started_at,
        }
    }
}
