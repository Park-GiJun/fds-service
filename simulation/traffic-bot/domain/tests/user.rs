use sim_contracts::message::EligibilitySpecV1;
use traffic_bot_domain::user::EligibilityRule;

#[test]
fn maps_to_contract_spec() {
    let spec = EligibilityRule::new(10, 7, 90).unwrap().to_spec_v1();

    assert_eq!(
        spec,
        EligibilitySpecV1 {
            min_count: 10,
            min_span_days: 7,
            window_days: 90,
        }
    );
}

#[test]
fn rejects_invalid_values() {
    assert!(EligibilityRule::new(0, 7, 90).is_err());
    assert!(EligibilityRule::new(10, 91, 90).is_err());
}
