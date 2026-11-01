use traffic_bot::config::{AppConfig, ConfigError};

const DISCORD_BOT_TOKEN: &str = "DISCORD_BOT_TOKEN";
const DISCORD_GUILD_ID: &str = "DISCORD_GUILD_ID";

fn config_from(token: Option<&str>, guild_id: Option<&str>) -> Result<AppConfig, ConfigError> {
    AppConfig::from_lookup(|name| match name {
        DISCORD_BOT_TOKEN => token.map(str::to_owned),
        DISCORD_GUILD_ID => guild_id.map(str::to_owned),
        _ => None,
    })
}

#[test]
fn reads_required_values() {
    let config = config_from(Some("test-token"), Some("123")).unwrap();

    assert_eq!(config.discord.token(), "test-token");
    assert_eq!(config.discord.guild_id().get(), 123);
}

#[test]
fn missing_or_blank_value_fails() {
    assert_eq!(
        config_from(None, Some("123")).unwrap_err(),
        ConfigError::Missing(DISCORD_BOT_TOKEN)
    );
    assert_eq!(
        config_from(Some(" "), Some("123")).unwrap_err(),
        ConfigError::Missing(DISCORD_BOT_TOKEN)
    );
    assert_eq!(
        config_from(Some("test-token"), None).unwrap_err(),
        ConfigError::Missing(DISCORD_GUILD_ID)
    );
}

#[test]
fn invalid_guild_id_fails() {
    for guild_id in ["abc", "0"] {
        assert_eq!(
            config_from(Some("test-token"), Some(guild_id)).unwrap_err(),
            ConfigError::Invalid(DISCORD_GUILD_ID)
        );
    }
}

#[test]
fn debug_output_hides_token() {
    let config = config_from(Some("test-token"), Some("123")).unwrap();

    assert!(!format!("{config:?}").contains("test-token"));
}
