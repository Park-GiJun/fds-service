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

#[cfg(test)]
mod tests {
    use super::*;

    const RUN_ID: Uuid = Uuid::from_u128(0x019a1f2e_0000_7000_8000_000000000001);
    const OTHER_RUN_ID: Uuid = Uuid::from_u128(0x019a1f2e_0000_7000_8000_000000000002);

    fn user(value: &str) -> UserId {
        UserId::new(value).unwrap()
    }

    #[test]
    fn same_input_gives_same_key() {
        let first = IdempotencyKeys::new(42, RUN_ID).of(&user("u_000001"), 3);
        let second = IdempotencyKeys::new(42, RUN_ID).of(&user("u_000001"), 3);

        assert_eq!(first, second);
    }

    #[test]
    fn any_different_input_gives_different_key() {
        let key = IdempotencyKeys::new(42, RUN_ID).of(&user("u_000001"), 3);

        assert_ne!(
            IdempotencyKeys::new(43, RUN_ID).of(&user("u_000001"), 3),
            key
        );
        assert_ne!(
            IdempotencyKeys::new(42, OTHER_RUN_ID).of(&user("u_000001"), 3),
            key
        );
        assert_ne!(
            IdempotencyKeys::new(42, RUN_ID).of(&user("u_000002"), 3),
            key
        );
        assert_ne!(
            IdempotencyKeys::new(42, RUN_ID).of(&user("u_000001"), 4),
            key
        );
    }

    #[test]
    fn key_is_canonical_36_char_uuid() {
        let key = IdempotencyKeys::new(42, RUN_ID).of(&user("u_000001"), 0);

        assert_eq!(key.to_string().len(), 36);
    }
}
