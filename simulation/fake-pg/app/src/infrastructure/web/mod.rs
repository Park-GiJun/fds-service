mod payment;

use std::io;
use std::net::Ipv4Addr;

use axum::Router;
use axum::routing::post;
use tokio::net::TcpListener;
use tokio::signal;
use tracing::info;

use crate::application::payment::handler::PaymentCommandHandler;

const PORT: u16 = 19320;

pub async fn run(handler: PaymentCommandHandler) -> io::Result<()> {
    let listener = TcpListener::bind((Ipv4Addr::UNSPECIFIED, PORT)).await?;
    info!(port = PORT, "web 서버 시작");
    axum::serve(listener, router(handler))
        .with_graceful_shutdown(async {
            signal::ctrl_c().await.ok();
        })
        .await
}

pub fn router(handler: PaymentCommandHandler) -> Router {
    Router::new()
        .route("/v1/payments", post(payment::authorize))
        .with_state(handler)
}
