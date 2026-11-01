use std::collections::BTreeMap;

use chrono::{DateTime, Utc};
use sim_contracts::vo::Scenario;
use traffic_bot_domain::persona::{Persona, PersonaSpecModel};
use traffic_bot_domain::run::RunSpecModel;
use traffic_bot_domain::user::EligibilityRule;
use uuid::Uuid;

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
