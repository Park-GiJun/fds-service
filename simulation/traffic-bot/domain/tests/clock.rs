use chrono::{DateTime, TimeDelta, Utc};
use sim_contracts::vo::SimulationPhase;
use traffic_bot_domain::clock::{SimulationClock, WallClock};
use traffic_bot_domain::error::DomainError;

struct FixedClock(DateTime<Utc>);

impl WallClock for FixedClock {
    fn now(&self) -> DateTime<Utc> {
        self.0
    }
}

fn at(value: &str) -> DateTime<Utc> {
    value.parse().unwrap()
}

fn started() -> SimulationClock<FixedClock> {
    SimulationClock::start(FixedClock(at("2026-10-26T00:00:00.123456789Z")), 90).unwrap()
}

#[test]
fn starts_from_truncated_t0_minus_catch_up_days() {
    let clock = started();

    assert_eq!(clock.t0(), at("2026-10-26T00:00:00.123456Z"));
    assert_eq!(clock.origin(), clock.t0() - TimeDelta::days(90));
    assert_eq!(clock.now(), clock.origin());
    assert_eq!(clock.phase_at(clock.now()), SimulationPhase::CatchUp);
}

#[test]
fn advance_moves_forward_and_truncates_to_micros() {
    let clock = started();
    let target = clock.origin() + TimeDelta::days(1) + TimeDelta::nanoseconds(999);

    clock.advance_to(target).unwrap();

    assert_eq!(clock.now(), clock.origin() + TimeDelta::days(1));
}

#[test]
fn earlier_time_does_not_move_clock_backward() {
    let clock = started();
    let later = clock.origin() + TimeDelta::days(2);
    clock.advance_to(later).unwrap();

    clock
        .advance_to(clock.origin() + TimeDelta::days(1))
        .unwrap();

    assert_eq!(clock.now(), later);
}

#[test]
fn rejects_time_ahead_of_wall_clock() {
    let clock = started();

    let result = clock.advance_to(clock.t0() + TimeDelta::microseconds(1));

    assert!(matches!(
        result,
        Err(DomainError::VirtualTimeAheadOfWall { .. })
    ));
}

#[test]
fn rejects_time_before_origin() {
    let clock = started();

    let result = clock.advance_to(clock.origin() - TimeDelta::microseconds(1));

    assert!(matches!(
        result,
        Err(DomainError::VirtualTimeBeforeOrigin { .. })
    ));
}

#[test]
fn reaching_t0_switches_to_realtime_wall_clock() {
    let clock = started();

    clock.advance_to(clock.t0()).unwrap();

    assert_eq!(clock.phase_at(clock.t0()), SimulationPhase::Realtime);
    assert_eq!(clock.now(), at("2026-10-26T00:00:00.123456Z"));
}

#[test]
fn rejects_zero_catch_up_days() {
    let result = SimulationClock::start(FixedClock(at("2026-10-26T00:00:00Z")), 0);

    assert!(matches!(result, Err(DomainError::InvalidCatchUpDays(0))));
}
