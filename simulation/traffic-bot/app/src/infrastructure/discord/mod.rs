mod echo;

use serenity::all::{
    Client, Context, EventHandler, GatewayIntents, GuildId, Http, Interaction, Ready,
};
use serenity::async_trait;
use tokio::signal;
use tracing::{error, info};

use crate::application::echo::EchoCommandHandler;
use crate::config::DiscordConfig;

pub async fn run(
    config: &DiscordConfig,
    echo_handler: EchoCommandHandler,
) -> Result<(), Box<serenity::Error>> {
    register_commands(config).await?;

    let mut client = Client::builder(config.token(), GatewayIntents::empty())
        .event_handler(DiscordAdapter { echo_handler })
        .await?;

    let shard_manager = client.shard_manager.clone();
    tokio::spawn(async move {
        if signal::ctrl_c().await.is_ok() {
            shard_manager.shutdown_all().await;
        }
    });

    client.start().await?;
    Ok(())
}

async fn register_commands(config: &DiscordConfig) -> Result<(), Box<serenity::Error>> {
    let http = Http::new(config.token());
    let application = http.get_current_application_info().await?;
    http.set_application_id(application.id);

    let guild_id = GuildId::new(config.guild_id().get());
    guild_id
        .set_commands(&http, vec![echo::definition()])
        .await?;
    info!(guild_id = %guild_id, "Discord 명령 등록 완료");
    Ok(())
}

struct DiscordAdapter {
    echo_handler: EchoCommandHandler,
}

#[async_trait]
impl EventHandler for DiscordAdapter {
    async fn ready(&self, _ctx: Context, ready: Ready) {
        info!(bot = %ready.user.name, "Discord 연결 완료");
    }

    async fn interaction_create(&self, ctx: Context, interaction: Interaction) {
        let Interaction::Command(command) = interaction else {
            return;
        };
        if command.data.name != echo::NAME {
            return;
        }
        if let Err(cause) = echo::handle(&ctx, &command, &self.echo_handler).await {
            error!(command = echo::NAME, %cause, "Discord 명령 처리 실패");
        }
    }
}
