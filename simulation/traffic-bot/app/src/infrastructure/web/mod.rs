mod echo;
mod run;

use std::io;
use std::net::Ipv4Addr;

use axum::Router;
use axum::routing::{get, post};
use tokio::net::TcpListener;
use tokio::signal;
use tracing::info;

use crate::application::echo::EchoCommandHandler;

const PORT: u16 = 19322;

pub async fn run(echo_handler: EchoCommandHandler) -> io::Result<()> {
    let listener = TcpListener::bind((Ipv4Addr::UNSPECIFIED, PORT)).await?;
    info!(port = PORT, "web 서버 시작");
    axum::serve(listener, router(echo_handler))
        .with_graceful_shutdown(async {
            signal::ctrl_c().await.ok();
        })
        .await
}

pub fn router(echo_handler: EchoCommandHandler) -> Router {
    Router::new()
        .route("/api/sim/echo", post(echo::echo))
        .route("/api/sim/runs/current", get(run::current))
        .with_state(echo_handler)
}
