use chrono::{DateTime, SubsecRound, Utc};
use sim_contracts::message::TransactionAuthorizedV1;
use sim_contracts::vo::{TxnId, UserId};

use crate::error::DomainError;

const MICROSECOND_DIGITS: u16 = 6;

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PaymentFields {
    pub user_id: String,
    pub merchant_id: String,
    pub mcc: String,
    pub amount: i64,
    pub currency: String,
    pub channel: String,
    pub country: String,
    pub card_masked: String,
    pub simulated_approved_at: Option<DateTime<Utc>>,
}

#[derive(Debug, Clone, PartialEq, Eq)]
pub struct PaymentModel {
    user_id: UserId,
    fields: PaymentFields,
}

impl PaymentModel {
    pub fn new(fields: PaymentFields) -> Result<Self, DomainError> {
        let user_id = UserId::new(fields.user_id.as_str())
            .map_err(|cause| DomainError::InvalidPayment(cause.to_string()))?;
        if fields.amount <= 0 {
            return Err(DomainError::InvalidPayment(format!(
                "amount 는 0 보다 커야 한다: {}",
                fields.amount
            )));
        }
        let is_currency_code =
            fields.currency.len() == 3 && fields.currency.bytes().all(|b| b.is_ascii_uppercase());
        if !is_currency_code {
            return Err(DomainError::InvalidPayment(format!(
                "currency 는 대문자 세 글자여야 한다: {}",
                fields.currency
            )));
        }
        let required = [
            ("merchantId", &fields.merchant_id),
            ("mcc", &fields.mcc),
            ("channel", &fields.channel),
            ("country", &fields.country),
            ("cardMasked", &fields.card_masked),
        ];
        for (name, value) in required {
            if value.trim().is_empty() {
                return Err(DomainError::InvalidPayment(format!(
                    "{name} 는 비어 있을 수 없다"
                )));
            }
        }
        Ok(Self { user_id, fields })
    }

    pub fn user_id(&self) -> &UserId {
        &self.user_id
    }

    pub fn amount(&self) -> i64 {
        self.fields.amount
    }

    pub fn currency(&self) -> &str {
        &self.fields.currency
    }

    pub fn decide_approved_at(&self, now: DateTime<Utc>) -> Result<DateTime<Utc>, DomainError> {
        let now = now.trunc_subsecs(MICROSECOND_DIGITS);
        let Some(simulated) = self.fields.simulated_approved_at else {
            return Ok(now);
        };
        let at = simulated.trunc_subsecs(MICROSECOND_DIGITS);
        if at > now {
            return Err(DomainError::ApprovedAtInFuture { at, now });
        }
        Ok(at)
    }

    pub fn to_event(&self, txn_id: &TxnId, approved_at: DateTime<Utc>) -> TransactionAuthorizedV1 {
        TransactionAuthorizedV1 {
            txn_id: txn_id.as_str().to_owned(),
            user_id: self.user_id.as_str().to_owned(),
            card_masked: self.fields.card_masked.clone(),
            merchant_id: self.fields.merchant_id.clone(),
            mcc: self.fields.mcc.clone(),
            amount: self.fields.amount,
            currency: self.fields.currency.clone(),
            channel: self.fields.channel.clone(),
            country: self.fields.country.clone(),
            approved_at,
        }
    }
}
