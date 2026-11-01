use std::error::Error;

use tracing_subscriber::EnvFilter;
use traffic_bot::application::echo::EchoCommandHandler;
use traffic_bot::config::AppConfig;
use traffic_bot::infrastructure::{discord, web};

#[tokio::main]
async fn main() -> Result<(), Box<dyn Error>> {
    dotenvy::dotenv().ok();
    tracing_subscriber::fmt()
        .with_env_filter(
            EnvFilter::try_from_default_env().unwrap_or_else(|_| EnvFilter::new("info")),
        )
        .init();

    let config = AppConfig::from_env()?;
    let discord = async {
        discord::run(&config.discord, EchoCommandHandler)
            .await
            .map_err(|cause| -> Box<dyn Error> { cause })
    };
    let web = async {
        web::run(EchoCommandHandler)
            .await
            .map_err(|cause| -> Box<dyn Error> { Box::new(cause) })
    };
    tokio::try_join!(discord, web)?;
    Ok(())
}
