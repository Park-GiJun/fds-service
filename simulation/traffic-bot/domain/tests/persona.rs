use sim_contracts::message::PersonaSpecV1;
use traffic_bot_domain::error::DomainError;
use traffic_bot_domain::persona::{Persona, PersonaSpecModel};

fn spec(ratio: u32, median: i64, sigma: f64, rate: f64) -> Result<PersonaSpecModel, DomainError> {
    PersonaSpecModel::new(Persona::OfficeWorker, ratio, median, sigma, rate, vec![])
}

#[test]
fn maps_to_contract_spec() {
    let model = PersonaSpecModel::new(
        Persona::Subscriber,
        15,
        9_900,
        0.0,
        0.2,
        vec![9_900, 14_900],
    )
    .unwrap();

    assert_eq!(
        model.to_spec_v1(),
        PersonaSpecV1 {
            persona: "SUBSCRIBER".to_owned(),
            ratio_percent: 15,
            median_krw: 9_900,
            sigma: 0.0,
            daily_rate: 0.2,
            fixed_amounts_krw: vec![9_900, 14_900],
        }
    );
}

#[test]
fn rejects_out_of_range_values() {
    assert!(spec(101, 25_000, 0.7, 0.7).is_err());
    assert!(spec(40, 99, 0.7, 0.7).is_err());
    assert!(spec(40, 25_000, -0.1, 0.7).is_err());
    assert!(spec(40, 25_000, f64::NAN, 0.7).is_err());
    assert!(spec(40, 25_000, 0.7, 0.0).is_err());
    assert!(spec(40, 25_000, 0.7, f64::NAN).is_err());
}

#[test]
fn rejects_too_small_fixed_amount() {
    let result = PersonaSpecModel::new(Persona::Subscriber, 15, 9_900, 0.0, 0.2, vec![99]);

    assert!(result.is_err());
}
