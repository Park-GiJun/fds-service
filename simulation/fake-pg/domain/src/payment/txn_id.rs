use sim_contracts::vo::TxnId;

const CROCKFORD: &[u8; 32] = b"0123456789ABCDEFGHJKMNPQRSTVWXYZ";
const ULID_LENGTH: u32 = 26;
const BITS_PER_CHAR: u32 = 5;
const RANDOM_BITS: u32 = 80;
const TIME_MASK: u128 = (1 << 48) - 1;
const RANDOM_MASK: u128 = (1 << RANDOM_BITS) - 1;

pub fn new_txn_id(millis: u64, random: u128) -> TxnId {
    let value = ((u128::from(millis) & TIME_MASK) << RANDOM_BITS) | (random & RANDOM_MASK);
    let ulid: String = (0..ULID_LENGTH)
        .rev()
        .map(|position| {
            let index = (value >> (position * BITS_PER_CHAR)) & 0b1_1111;
            char::from(CROCKFORD[index as usize])
        })
        .collect();
    TxnId::new(format!("pg_{ulid}")).expect("pg_ 접두어가 있어 비어 있을 수 없다")
}
