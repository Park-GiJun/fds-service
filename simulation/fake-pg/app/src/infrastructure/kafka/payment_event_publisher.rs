use std::time::Duration;

use rdkafka::producer::{FutureProducer, FutureRecord};
use sim_contracts::envelope::EventEnvelope;
use sim_contracts::message::TransactionAuthorizedV1;
use sim_contracts::topics::TRANSACTION_AUTHORIZED_V1;
use thiserror::Error;
use uuid::Uuid;

const EVENT_TYPE: &str = "payment.transaction.authorized";
const SCHEMA_VERSION: u32 = 1;
const PRODUCER: &str = "fake-pg";
const QUEUE_TIMEOUT: Duration = Duration::from_secs(5);

#[derive(Debug, Error)]
pub enum PublishError {
    #[error("이벤트를 직렬화할 수 없다: {0}")]
    Serialize(#[from] serde_json::Error),
    #[error("이벤트를 발행할 수 없다: {0}")]
    Send(#[from] rdkafka::error::KafkaError),
}

#[derive(Clone)]
pub struct PaymentEventPublisher {
    producer: FutureProducer,
}

impl PaymentEventPublisher {
    pub fn new(producer: FutureProducer) -> Self {
        Self { producer }
    }

    pub async fn publish(&self, event: &TransactionAuthorizedV1) -> Result<(), PublishError> {
        let envelope = EventEnvelope {
            event_id: Uuid::now_v7().to_string(),
            event_type: EVENT_TYPE.to_owned(),
            schema_version: SCHEMA_VERSION,
            occurred_at: event.approved_at,
            producer: PRODUCER.to_owned(),
            payload: event,
        };
        let value = serde_json::to_string(&envelope)?;
        let record = FutureRecord::to(TRANSACTION_AUTHORIZED_V1)
            .key(&event.user_id)
            .payload(&value);
        self.producer
            .send(record, QUEUE_TIMEOUT)
            .await
            .map_err(|(cause, _)| cause)?;
        Ok(())
    }
}
