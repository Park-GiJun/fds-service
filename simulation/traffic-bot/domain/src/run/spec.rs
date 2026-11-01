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

#[cfg(test)]
mod tests {
    use super::*;
    use crate::persona::Persona;

    #[test]
    fn maps_to_run_started_contract() {
        let at: DateTime<Utc> = "2026-10-16T05:00:00Z".parse().unwrap();
        let spec = RunSpecModel {
            run_id: Uuid::from_u128(0x0192f0c0_0000_7000_8000_000000000001),
            seed: 42,
            t0: at,
            started_at: at,
            catch_up_days: 90,
            catch_up_tps: 500,
            user_count: 10_000,
            new_user_percent: 5,
            personas: vec![
                PersonaSpecModel::new(Persona::OfficeWorker, 40, 25_000, 0.7, 0.7, vec![]).unwrap(),
            ],
            scenario_quantities: BTreeMap::from([(Scenario::Spike10x, 300)]),
            eligibility: EligibilityRule::new(10, 7, 90).unwrap(),
        };

        let message = spec.to_run_started_v1();

        assert_eq!(message.run_id, "0192f0c0-0000-7000-8000-000000000001");
        assert_eq!(message.personas[0].persona, "OFFICE_WORKER");
        assert_eq!(message.eligibility.window_days, 90);
        assert_eq!(message.scenario_quantities[&Scenario::Spike10x], 300);
    }
}
