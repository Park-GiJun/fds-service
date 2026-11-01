use std::env;

use thiserror::Error;

const FAKEPG_DB: &str = "FAKEPG_DB";
const DB_USERNAME: &str = "DB_USERNAME";
const DB_PASSWORD: &str = "DB_PASSWORD";
const KAFKA_BOOTSTRAP_SERVERS: &str = "KAFKA_BOOTSTRAP_SERVERS";

#[derive(Debug, Error, PartialEq, Eq)]
pub enum ConfigError {
    #[error("환경변수 {0} 가 없다")]
    Missing(&'static str),
}

#[derive(Clone)]
pub struct DbConfig {
    pub address: String,
    pub username: String,
    pub password: String,
}

#[derive(Clone)]
pub struct KafkaConfig {
    pub bootstrap_servers: String,
}

#[derive(Clone)]
pub struct AppConfig {
    pub db: DbConfig,
    pub kafka: KafkaConfig,
}

impl AppConfig {
    pub fn from_env() -> Result<Self, ConfigError> {
        Ok(Self {
            db: DbConfig {
                address: required(FAKEPG_DB)?,
                username: required(DB_USERNAME)?,
                password: required(DB_PASSWORD)?,
            },
            kafka: KafkaConfig {
                bootstrap_servers: required(KAFKA_BOOTSTRAP_SERVERS)?,
            },
        })
    }
}

fn required(name: &'static str) -> Result<String, ConfigError> {
    env::var(name)
        .ok()
        .filter(|value| !value.trim().is_empty())
        .ok_or(ConfigError::Missing(name))
}
