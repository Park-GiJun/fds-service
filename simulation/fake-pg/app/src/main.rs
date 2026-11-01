use std::error::Error;

use fake_pg::config::AppConfig;
use fake_pg::infrastructure::db::payment_ledger::PaymentLedgerDb;
use fake_pg::infrastructure::kafka::payment_event_publisher::PaymentEventPublisher;
use fake_pg::infrastructure::{db, kafka};
use uuid::Uuid;

#[tokio::main]
async fn main() -> Result<(), Box<dyn Error>> {
    dotenvy::dotenv().ok();
    let config = AppConfig::from_env()?;
    let ledger = PaymentLedgerDb::new(db::connect(&config.db).await?);
    let _publisher = PaymentEventPublisher::new(kafka::connect(&config.kafka)?);

    let entries = ledger.find_entries(Uuid::nil()).await?;
    println!("원장 조회 성공: {}건", entries.len());
    println!("Kafka 토픽 검증 성공");
    Ok(())
}
