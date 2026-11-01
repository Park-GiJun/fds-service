use sim_contracts::message::EligibilitySpecV1;

use crate::error::DomainError;

#[derive(Debug, Clone, Copy, PartialEq, Eq)]
pub struct EligibilityRule {
    min_count: u32,
    min_span_days: u32,
    window_days: u32,
}

impl EligibilityRule {
    pub fn new(min_count: u32, min_span_days: u32, window_days: u32) -> Result<Self, DomainError> {
        if min_count < 1 {
            return Err(DomainError::InvalidEligibilityRule(format!(
                "minCount 는 1 이상이어야 한다: {min_count}"
            )));
        }
        if window_days < min_span_days {
            return Err(DomainError::InvalidEligibilityRule(format!(
                "windowDays 는 minSpanDays 이상이어야 한다: {window_days} < {min_span_days}"
            )));
        }
        Ok(Self {
            min_count,
            min_span_days,
            window_days,
        })
    }

    pub fn to_spec_v1(self) -> EligibilitySpecV1 {
        EligibilitySpecV1 {
            min_count: self.min_count,
            min_span_days: self.min_span_days,
            window_days: self.window_days,
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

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
}
