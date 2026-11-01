use std::error::Error;

use tracing_subscriber::EnvFilter;
use traffic_bot::application::echo::EchoCommandHandler;
use traffic_bot::config::AppConfig;
use traffic_bot::infrastructure::discord;

#[tokio::main]
async fn main() -> Result<(), Box<dyn Error>> {
    dotenvy::dotenv().ok();
    tracing_subscriber::fmt()
        .with_env_filter(
            EnvFilter::try_from_default_env().unwrap_or_else(|_| EnvFilter::new("info")),
        )
        .init();

    let config = AppConfig::from_env()?;
    discord::run(&config.discord, EchoCommandHandler).await?;
    Ok(())
}
