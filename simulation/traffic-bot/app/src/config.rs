use std::env;
use std::fmt;
use std::num::NonZeroU64;

use thiserror::Error;

const DISCORD_BOT_TOKEN: &str = "DISCORD_BOT_TOKEN";
const DISCORD_GUILD_ID: &str = "DISCORD_GUILD_ID";

#[derive(Debug, Error, PartialEq, Eq)]
pub enum ConfigError {
    #[error("환경변수 {0} 가 없다")]
    Missing(&'static str),
    #[error("환경변수 {0} 값이 올바르지 않다")]
    Invalid(&'static str),
}

#[derive(Debug, Clone)]
pub struct AppConfig {
    pub discord: DiscordConfig,
}

impl AppConfig {
    pub fn from_env() -> Result<Self, ConfigError> {
        Self::from_lookup(|name| env::var(name).ok())
    }

    pub fn from_lookup(lookup: impl Fn(&str) -> Option<String>) -> Result<Self, ConfigError> {
        let required = |name: &'static str| {
            lookup(name)
                .filter(|value| !value.trim().is_empty())
                .ok_or(ConfigError::Missing(name))
        };
        let token = required(DISCORD_BOT_TOKEN)?;
        let guild_id = required(DISCORD_GUILD_ID)?
            .parse()
            .map_err(|_| ConfigError::Invalid(DISCORD_GUILD_ID))?;
        Ok(Self {
            discord: DiscordConfig { token, guild_id },
        })
    }
}

#[derive(Clone)]
pub struct DiscordConfig {
    token: String,
    guild_id: NonZeroU64,
}

impl DiscordConfig {
    pub fn token(&self) -> &str {
        &self.token
    }

    pub fn guild_id(&self) -> NonZeroU64 {
        self.guild_id
    }
}

impl fmt::Debug for DiscordConfig {
    fn fmt(&self, f: &mut fmt::Formatter<'_>) -> fmt::Result {
        f.debug_struct("DiscordConfig")
            .field("guild_id", &self.guild_id)
            .finish_non_exhaustive()
    }
}

#[cfg(test)]
mod tests {
    use super::*;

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
}
