pub mod payment_event_publisher;

use std::time::Duration;

use rdkafka::ClientConfig;
use rdkafka::error::KafkaError;
use rdkafka::producer::{FutureProducer, Producer};
use sim_contracts::topics::TRANSACTION_AUTHORIZED_V1;
use thiserror::Error;

use crate::config::KafkaConfig;

const EXPECTED_PARTITIONS: usize = 12;
const METADATA_TIMEOUT: Duration = Duration::from_secs(10);
const MESSAGE_TIMEOUT_MS: &str = "10000";

#[derive(Debug, Error)]
pub enum KafkaSetupError {
    #[error("Kafka 클라이언트 오류: {0}")]
    Client(#[from] KafkaError),
    #[error("토픽 {0} 이 없다")]
    TopicMissing(&'static str),
    #[error("토픽 {topic} 의 파티션 수가 {expected} 이어야 하는데 {actual} 이다")]
    PartitionCountMismatch {
        topic: &'static str,
        expected: usize,
        actual: usize,
    },
}

pub fn connect(config: &KafkaConfig) -> Result<FutureProducer, KafkaSetupError> {
    let producer: FutureProducer = ClientConfig::new()
        .set("bootstrap.servers", &config.bootstrap_servers)
        .set("acks", "all")
        .set("enable.idempotence", "true")
        .set("partitioner", "murmur2_random")
        .set("message.timeout.ms", MESSAGE_TIMEOUT_MS)
        .create()?;
    verify_partitions(&producer)?;
    Ok(producer)
}

fn verify_partitions(producer: &FutureProducer) -> Result<(), KafkaSetupError> {
    let metadata = producer.client().fetch_metadata(None, METADATA_TIMEOUT)?;
    let topic = metadata
        .topics()
        .iter()
        .find(|topic| topic.name() == TRANSACTION_AUTHORIZED_V1)
        .ok_or(KafkaSetupError::TopicMissing(TRANSACTION_AUTHORIZED_V1))?;
    let actual = topic.partitions().len();
    if actual != EXPECTED_PARTITIONS {
        return Err(KafkaSetupError::PartitionCountMismatch {
            topic: TRANSACTION_AUTHORIZED_V1,
            expected: EXPECTED_PARTITIONS,
            actual,
        });
    }
    Ok(())
}
