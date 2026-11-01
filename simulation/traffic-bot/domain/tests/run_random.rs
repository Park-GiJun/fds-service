use std::collections::HashSet;

use traffic_bot_domain::run::{RunRandom, SplitMix64};

#[test]
fn matches_known_splitmix64_output() {
    assert_eq!(SplitMix64::new(0).next_u64(), 0xE220_A839_7B1D_CDAF);
}

#[test]
fn same_seed_and_index_give_same_sequence() {
    let mut first = RunRandom::new(42).for_user(7);
    let mut second = RunRandom::new(42).for_user(7);

    for _ in 0..5 {
        assert_eq!(first.next_u64(), second.next_u64());
    }
}

#[test]
fn using_another_user_does_not_change_user_sequence() {
    let expected = RunRandom::new(42).for_user(3).next_u64();
    let random = RunRandom::new(42);
    random.for_user(9).next_u64();

    assert_eq!(random.for_user(3).next_u64(), expected);
}

#[test]
fn streams_do_not_overlap() {
    let random = RunRandom::new(42);
    let values: HashSet<u64> = [
        random.for_population().next_u64(),
        random.for_plan().next_u64(),
        random.for_user(0).next_u64(),
        random.for_realtime().next_u64(),
    ]
    .into();

    assert_eq!(values.len(), 4);
}

#[test]
fn different_seed_gives_different_sequence() {
    assert_ne!(
        RunRandom::new(1).for_user(0).next_u64(),
        RunRandom::new(2).for_user(0).next_u64()
    );
}

#[test]
fn negative_seed_is_allowed() {
    assert_eq!(
        RunRandom::new(-1).for_plan().next_u64(),
        RunRandom::new(-1).for_plan().next_u64()
    );
}
