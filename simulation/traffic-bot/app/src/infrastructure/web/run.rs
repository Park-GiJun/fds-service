use axum::Json;
use axum::http::StatusCode;
use serde::Serialize;

const RUN_NOT_FOUND: &str = "RUN_NOT_FOUND";

#[derive(Debug, Serialize)]
pub struct ErrorResponse {
    code: &'static str,
}

pub async fn current() -> (StatusCode, Json<ErrorResponse>) {
    (
        StatusCode::NOT_FOUND,
        Json(ErrorResponse {
            code: RUN_NOT_FOUND,
        }),
    )
}
