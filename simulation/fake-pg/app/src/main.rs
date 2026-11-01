use std::error::Error;

use fake_pg::application::payment::handler::PaymentCommandHandler;
use fake_pg::config::AppConfig;
use fake_pg::infrastructure::db::payment_ledger::PaymentLedgerDb;
use fake_pg::infrastructure::kafka::payment_event_publisher::PaymentEventPublisher;
use fake_pg::infrastructure::{db, kafka, web};
use tracing_subscriber::EnvFilter;

#[tokio::main]
async fn main() -> Result<(), Box<dyn Error>> {
    dotenvy::dotenv().ok();
    tracing_subscriber::fmt()
        .with_env_filter(
            EnvFilter::try_from_default_env().unwrap_or_else(|_| EnvFilter::new("info")),
        )
        .init();

    let config = AppConfig::from_env()?;
    let ledger = PaymentLedgerDb::new(db::connect(&config.db).await?);
    let publisher = PaymentEventPublisher::new(kafka::connect(&config.kafka)?);
    web::run(PaymentCommandHandler::new(ledger, publisher)).await?;
    Ok(())
}
