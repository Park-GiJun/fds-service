use sim_contracts::message::PersonaSpecV1;

use crate::error::DomainError;

const MIN_AMOUNT_KRW: i64 = 100;

#[derive(Debug, Clone, Copy, PartialEq, Eq, Hash)]
pub enum Persona {
    Student,
    OfficeWorker,
    HighSpender,
    Subscriber,
}

impl Persona {
    pub fn as_str(self) -> &'static str {
        match self {
            Self::Student => "STUDENT",
            Self::OfficeWorker => "OFFICE_WORKER",
            Self::HighSpender => "HIGH_SPENDER",
            Self::Subscriber => "SUBSCRIBER",
        }
    }
}

#[derive(Debug, Clone, PartialEq)]
pub struct PersonaSpecModel {
    persona: Persona,
    ratio_percent: u32,
    median_krw: i64,
    sigma: f64,
    daily_rate: f64,
    fixed_amounts_krw: Vec<i64>,
}

impl PersonaSpecModel {
    pub fn new(
        persona: Persona,
        ratio_percent: u32,
        median_krw: i64,
        sigma: f64,
        daily_rate: f64,
        fixed_amounts_krw: Vec<i64>,
    ) -> Result<Self, DomainError> {
        let invalid = |reason: String| Err(DomainError::InvalidPersonaSpec(reason));
        if ratio_percent > 100 {
            return invalid(format!(
                "ratioPercent 는 0..=100 이어야 한다: {ratio_percent}"
            ));
        }
        if median_krw < MIN_AMOUNT_KRW {
            return invalid(format!(
                "medianKrw 는 {MIN_AMOUNT_KRW} 이상이어야 한다: {median_krw}"
            ));
        }
        if sigma.is_nan() || sigma < 0.0 {
            return invalid(format!("sigma 는 0 이상이어야 한다: {sigma}"));
        }
        if daily_rate.is_nan() || daily_rate <= 0.0 {
            return invalid(format!("dailyRate 는 0 보다 커야 한다: {daily_rate}"));
        }
        if fixed_amounts_krw.iter().any(|&a| a < MIN_AMOUNT_KRW) {
            return invalid(format!(
                "fixedAmountsKrw 는 {MIN_AMOUNT_KRW} 이상이어야 한다: {fixed_amounts_krw:?}"
            ));
        }
        Ok(Self {
            persona,
            ratio_percent,
            median_krw,
            sigma,
            daily_rate,
            fixed_amounts_krw,
        })
    }

    pub fn to_spec_v1(&self) -> PersonaSpecV1 {
        PersonaSpecV1 {
            persona: self.persona.as_str().to_owned(),
            ratio_percent: self.ratio_percent,
            median_krw: self.median_krw,
            sigma: self.sigma,
            daily_rate: self.daily_rate,
            fixed_amounts_krw: self.fixed_amounts_krw.clone(),
        }
    }
}
