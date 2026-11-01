use chrono::{DateTime, Utc};
use thiserror::Error;

#[derive(Debug, Error, PartialEq)]
pub enum DomainError {
    #[error("잘못된 페르소나 명세: {0}")]
    InvalidPersonaSpec(String),
    #[error("잘못된 자격 규칙: {0}")]
    InvalidEligibilityRule(String),
    #[error("catchUpDays 는 1 이상이어야 한다: {0}")]
    InvalidCatchUpDays(u32),
    #[error("가상 시각은 시작 시각보다 앞설 수 없다: {at} < {origin}")]
    VirtualTimeBeforeOrigin {
        at: DateTime<Utc>,
        origin: DateTime<Utc>,
    },
    #[error("가상 시각은 벽시계를 앞지를 수 없다: {at} > {wall}")]
    VirtualTimeAheadOfWall {
        at: DateTime<Utc>,
        wall: DateTime<Utc>,
    },
}
