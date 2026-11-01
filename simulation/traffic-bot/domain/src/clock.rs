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
