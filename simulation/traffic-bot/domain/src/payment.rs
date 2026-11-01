use sim_contracts::vo::UserId;
use uuid::Uuid;

#[derive(Debug, Clone, Copy)]
pub struct IdempotencyKeys {
    seed: i64,
    run_id: Uuid,
}

impl IdempotencyKeys {
    pub fn new(seed: i64, run_id: Uuid) -> Self {
        Self { seed, run_id }
    }

    pub fn of(&self, user_id: &UserId, sequence: u64) -> Uuid {
        let name = format!(
            "{}:{}:{}:{}",
            self.seed,
            self.run_id,
            user_id.as_str(),
            sequence
        );
        Uuid::new_v3(&Uuid::nil(), name.as_bytes())
    }
}
