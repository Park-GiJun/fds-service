use axum::Json;
use axum::extract::State;
use axum::extract::rejection::JsonRejection;
use axum::http::{HeaderMap, StatusCode};
use axum::response::{IntoResponse, Response};
use chrono::{DateTime, Utc};
use fake_pg_domain::error::DomainError;
use fake_pg_domain::payment::{PaymentFields, PaymentModel};
use serde::{Deserialize, Serialize};
use tracing::{Instrument, error, info_span};
use uuid::Uuid;

use crate::application::payment::command::{AuthorizePaymentCommand, AuthorizePaymentError};
use crate::application::payment::handler::PaymentCommandHandler;

const IDEMPOTENCY_KEY_HEADER: &str = "Idempotency-Key";
const CANONICAL_UUID_LENGTH: usize = 36;
const AUTHORIZED: &str = "AUTHORIZED";
const INVALID_PAYMENT_REQUEST: &str = "INVALID_PAYMENT_REQUEST";
const IDEMPOTENCY_KEY_MISMATCH: &str = "IDEMPOTENCY_KEY_MISMATCH";
const PG_UNAVAILABLE: &str = "PG_UNAVAILABLE";

#[derive(Debug, Deserialize)]
#[serde(rename_all = "camelCase")]
pub struct PaymentRequest {
    user_id: String,
    merchant_id: String,
    mcc: String,
    amount: i64,
    currency: String,
    channel: String,
    country: String,
    card_masked: String,
    simulated_approved_at: Option<DateTime<Utc>>,
}

impl PaymentRequest {
    fn into_fields(self) -> PaymentFields {
        PaymentFields {
            user_id: self.user_id,
            merchant_id: self.merchant_id,
            mcc: self.mcc,
            amount: self.amount,
            currency: self.currency,
            channel: self.channel,
            country: self.country,
            card_masked: self.card_masked,
            simulated_approved_at: self.simulated_approved_at,
        }
    }
}

#[derive(Debug, Serialize)]
#[serde(rename_all = "camelCase")]
pub struct PaymentResponse {
    status: &'static str,
    txn_id: String,
    approved_at: DateTime<Utc>,
}

#[derive(Debug, Serialize)]
struct ErrorBody {
    code: &'static str,
    message: String,
}

pub struct ApiError {
    status: StatusCode,
    code: &'static str,
    message: String,
}

impl ApiError {
    fn invalid(message: impl Into<String>) -> Self {
        Self {
            status: StatusCode::BAD_REQUEST,
            code: INVALID_PAYMENT_REQUEST,
            message: message.into(),
        }
    }
}

impl IntoResponse for ApiError {
    fn into_response(self) -> Response {
        let body = ErrorBody {
            code: self.code,
            message: self.message,
        };
        (self.status, Json(body)).into_response()
    }
}

impl From<DomainError> for ApiError {
    fn from(cause: DomainError) -> Self {
        match cause {
            DomainError::IdempotencyKeyMismatch => Self {
                status: StatusCode::UNPROCESSABLE_ENTITY,
                code: IDEMPOTENCY_KEY_MISMATCH,
                message: cause.to_string(),
            },
            DomainError::InvalidPayment(_) | DomainError::ApprovedAtInFuture { .. } => {
                Self::invalid(cause.to_string())
            }
            DomainError::UnknownEntryType(_) => unavailable(cause.to_string()),
        }
    }
}

impl From<AuthorizePaymentError> for ApiError {
    fn from(cause: AuthorizePaymentError) -> Self {
        match cause {
            AuthorizePaymentError::Domain(domain) => domain.into(),
            AuthorizePaymentError::Unavailable(reason) => {
                error!(%reason, "결제 처리 실패");
                unavailable(reason)
            }
        }
    }
}

fn unavailable(message: String) -> ApiError {
    ApiError {
        status: StatusCode::SERVICE_UNAVAILABLE,
        code: PG_UNAVAILABLE,
        message,
    }
}

pub async fn authorize(
    State(handler): State<PaymentCommandHandler>,
    headers: HeaderMap,
    request: Result<Json<PaymentRequest>, JsonRejection>,
) -> Result<Json<PaymentResponse>, ApiError> {
    let idempotency_key = idempotency_key(&headers)?;
    let Json(request) = request.map_err(|cause| ApiError::invalid(cause.body_text()))?;
    let command = AuthorizePaymentCommand {
        idempotency_key,
        payment: PaymentModel::new(request.into_fields())?,
    };
    let span = info_span!("payment", idempotencyKey = %idempotency_key);
    let result = handler.authorize_payment(&command).instrument(span).await?;
    Ok(Json(PaymentResponse {
        status: AUTHORIZED,
        txn_id: result.txn_id.as_str().to_owned(),
        approved_at: result.approved_at,
    }))
}

fn idempotency_key(headers: &HeaderMap) -> Result<Uuid, ApiError> {
    let invalid = || ApiError::invalid(format!("{IDEMPOTENCY_KEY_HEADER} 는 36자 UUID여야 한다"));
    let value = headers
        .get(IDEMPOTENCY_KEY_HEADER)
        .and_then(|value| value.to_str().ok())
        .ok_or_else(invalid)?;
    if value.len() != CANONICAL_UUID_LENGTH {
        return Err(invalid());
    }
    Uuid::try_parse(value).map_err(|_| invalid())
}
