use std::sync::atomic::{AtomicI64, Ordering};

use chrono::{DateTime, TimeDelta, Utc};
use sim_contracts::vo::SimulationPhase;

use crate::error::DomainError;

pub trait WallClock: Send + Sync {
    fn now(&self) -> DateTime<Utc>;
}

#[derive(Debug)]
pub struct SimulationClock<C> {
    wall_clock: C,
    t0: DateTime<Utc>,
    origin: DateTime<Utc>,
    virtual_micros: AtomicI64,
}

impl<C: WallClock> SimulationClock<C> {
    pub fn start(wall_clock: C, catch_up_days: u32) -> Result<Self, DomainError> {
        if catch_up_days < 1 {
            return Err(DomainError::InvalidCatchUpDays(catch_up_days));
        }
        let t0 = truncate(wall_clock.now());
        let origin = t0 - TimeDelta::days(i64::from(catch_up_days));
        Ok(Self {
            wall_clock,
            t0,
            origin,
            virtual_micros: AtomicI64::new(origin.timestamp_micros()),
        })
    }

    pub fn t0(&self) -> DateTime<Utc> {
        self.t0
    }

    pub fn origin(&self) -> DateTime<Utc> {
        self.origin
    }

    pub fn now(&self) -> DateTime<Utc> {
        let current = from_micros(self.virtual_micros.load(Ordering::Acquire), self.origin);
        match self.phase_at(current) {
            SimulationPhase::CatchUp => current,
            SimulationPhase::Realtime => self.wall_now(),
        }
    }

    pub fn phase_at(&self, at: DateTime<Utc>) -> SimulationPhase {
        if at < self.t0 {
            SimulationPhase::CatchUp
        } else {
            SimulationPhase::Realtime
        }
    }

    pub fn advance_to(&self, at: DateTime<Utc>) -> Result<(), DomainError> {
        if at < self.origin {
            return Err(DomainError::VirtualTimeBeforeOrigin {
                at,
                origin: self.origin,
            });
        }
        let wall = self.wall_now();
        if at > wall {
            return Err(DomainError::VirtualTimeAheadOfWall { at, wall });
        }
        self.virtual_micros
            .fetch_max(at.timestamp_micros(), Ordering::AcqRel);
        Ok(())
    }

    fn wall_now(&self) -> DateTime<Utc> {
        truncate(self.wall_clock.now())
    }
}

fn truncate(at: DateTime<Utc>) -> DateTime<Utc> {
    from_micros(at.timestamp_micros(), at)
}

fn from_micros(micros: i64, fallback: DateTime<Utc>) -> DateTime<Utc> {
    DateTime::from_timestamp_micros(micros).unwrap_or(fallback)
}

#[cfg(test)]
mod tests {
    use super::*;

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
}
