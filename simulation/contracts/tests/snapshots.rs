use serde_json::Value;
use sim_contracts::envelope::EventEnvelope;
use sim_contracts::message::{RunStartedV1, TransactionAuthorizedV1};
use sim_contracts::topics::{RUN_STARTED_V1, TRANSACTION_AUTHORIZED_V1};
use sim_contracts::vo::{Scenario, TxnId, UserId};

const RUN_STARTED_SNAPSHOT: &str =
    include_str!("../../../libs/contracts/src/test/resources/snapshots/sim.run.started.v1.json");

const TRANSACTION_AUTHORIZED_SNAPSHOT: &str = include_str!(
    "../../../libs/contracts/src/test/resources/snapshots/payment.transaction.authorized.v1.json"
);

#[test]
fn run_started_matches_kotlin_contract_snapshot() {
    let envelope: EventEnvelope<RunStartedV1> = serde_json::from_str(RUN_STARTED_SNAPSHOT).unwrap();
    let written = serde_json::to_value(&envelope).unwrap();
    let expected: Value = serde_json::from_str(RUN_STARTED_SNAPSHOT).unwrap();

    assert_eq!(written, expected);
    assert_eq!(format!("{}.v1", envelope.event_type), RUN_STARTED_V1);
}

#[test]
fn scenario_names_match_contract() {
    let names = [
        (Scenario::Normal, "NORMAL"),
        (Scenario::Spike10x, "SPIKE_10X"),
        (Scenario::Drift, "DRIFT"),
        (Scenario::ColdLarge, "COLD_LARGE"),
        (Scenario::LegitBigPurchase, "LEGIT_BIG_PURCHASE"),
    ];

    for (scenario, name) in names {
        assert_eq!(serde_json::to_value(scenario).unwrap(), name);
    }
}

#[test]
fn only_spike_and_cold_large_are_expected_anomalies() {
    assert!(Scenario::Spike10x.is_expected_anomaly());
    assert!(Scenario::ColdLarge.is_expected_anomaly());
    assert!(!Scenario::Normal.is_expected_anomaly());
    assert!(!Scenario::Drift.is_expected_anomaly());
    assert!(!Scenario::LegitBigPurchase.is_expected_anomaly());
}

#[test]
fn blank_user_id_is_rejected() {
    assert!(UserId::new("  ").is_err());
    assert_eq!(UserId::new("u_000001").unwrap().as_str(), "u_000001");
}

#[test]
fn transaction_authorized_matches_kotlin_contract_snapshot() {
    let envelope: EventEnvelope<TransactionAuthorizedV1> =
        serde_json::from_str(TRANSACTION_AUTHORIZED_SNAPSHOT).unwrap();
    let written = serde_json::to_value(&envelope).unwrap();
    let expected: Value = serde_json::from_str(TRANSACTION_AUTHORIZED_SNAPSHOT).unwrap();

    assert_eq!(written, expected);
    assert_eq!(
        format!("{}.v1", envelope.event_type),
        TRANSACTION_AUTHORIZED_V1
    );
}

#[test]
fn blank_txn_id_is_rejected() {
    assert!(TxnId::new("  ").is_err());
    assert_eq!(
        TxnId::new("pg_01JAH7Q4ZK3V9X2M5N8P6R1T0W")
            .unwrap()
            .as_str(),
        "pg_01JAH7Q4ZK3V9X2M5N8P6R1T0W"
    );
}
