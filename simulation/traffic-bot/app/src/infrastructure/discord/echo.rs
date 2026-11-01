use serenity::all::{
    CommandInteraction, CommandOptionType, Context, CreateAllowedMentions, CreateCommand,
    CreateCommandOption, EditInteractionResponse, ResolvedValue,
};
use tracing::info;

use crate::application::echo::{EchoCommandHandler, EchoMessageCommand};

pub const NAME: &str = "echo";

const OPTION_MESSAGE: &str = "message";
const MAX_MESSAGE_LENGTH: u16 = 2000;

pub fn definition() -> CreateCommand {
    CreateCommand::new(NAME)
        .description("입력한 내용을 그대로 돌려준다")
        .add_option(
            CreateCommandOption::new(CommandOptionType::String, OPTION_MESSAGE, "돌려받을 내용")
                .required(true)
                .max_length(MAX_MESSAGE_LENGTH),
        )
}

pub async fn handle(
    ctx: &Context,
    command: &CommandInteraction,
    handler: &EchoCommandHandler,
) -> Result<(), Box<serenity::Error>> {
    let message = message_option(command).unwrap_or_default().to_owned();
    info!(command = NAME, discord_user_id = %command.user.id, "Discord 명령 수신");

    command.defer(&ctx.http).await?;
    let result = handler.echo_message(EchoMessageCommand { message });
    command
        .edit_response(
            &ctx.http,
            EditInteractionResponse::new()
                .content(result.message)
                .allowed_mentions(CreateAllowedMentions::new()),
        )
        .await?;
    Ok(())
}

fn message_option(command: &CommandInteraction) -> Option<&str> {
    command
        .data
        .options()
        .into_iter()
        .find(|option| option.name == OPTION_MESSAGE)
        .and_then(|option| match option.value {
            ResolvedValue::String(value) => Some(value),
            _ => None,
        })
}
