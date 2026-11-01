pub mod payment_ledger;

use std::time::Duration;

use sqlx::PgPool;
use sqlx::postgres::{PgConnectOptions, PgPoolOptions};

use crate::config::DbConfig;

const MAX_CONNECTIONS: u32 = 10;
const ACQUIRE_TIMEOUT: Duration = Duration::from_secs(5);

pub async fn connect(config: &DbConfig) -> Result<PgPool, sqlx::Error> {
    let options: PgConnectOptions = format!("postgres://{}", config.address).parse()?;
    PgPoolOptions::new()
        .max_connections(MAX_CONNECTIONS)
        .acquire_timeout(ACQUIRE_TIMEOUT)
        .connect_with(
            options
                .username(&config.username)
                .password(&config.password),
        )
        .await
}
