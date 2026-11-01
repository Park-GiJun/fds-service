use axum::Json;
use axum::extract::State;
use serde::{Deserialize, Serialize};

use crate::application::echo::{EchoCommandHandler, EchoMessageCommand};

#[derive(Debug, Deserialize)]
pub struct EchoRequest {
    message: String,
}

#[derive(Debug, Serialize)]
pub struct EchoResponse {
    message: String,
}

pub async fn echo(
    State(handler): State<EchoCommandHandler>,
    Json(request): Json<EchoRequest>,
) -> Json<EchoResponse> {
    let result = handler.echo_message(EchoMessageCommand {
        message: request.message,
    });
    Json(EchoResponse {
        message: result.message,
    })
}
