const GOLDEN_GAMMA: u64 = 0x9E37_79B9_7F4A_7C15;
const MIX_1: u64 = 0xBF58_476D_1CE4_E5B9;
const MIX_2: u64 = 0x94D0_49BB_1331_11EB;

const POPULATION: u64 = 1;
const PLAN: u64 = 2;
const USER: u64 = 3;
const REALTIME: u64 = 4;

#[derive(Debug, Clone)]
pub struct SplitMix64 {
    state: u64,
}

impl SplitMix64 {
    pub fn new(state: u64) -> Self {
        Self { state }
    }

    pub fn next_u64(&mut self) -> u64 {
        self.state = self.state.wrapping_add(GOLDEN_GAMMA);
        finalize(self.state)
    }
}

#[derive(Debug, Clone, Copy)]
pub struct RunRandom {
    seed: u64,
}

impl RunRandom {
    pub fn new(seed: i64) -> Self {
        Self {
            seed: u64::from_ne_bytes(seed.to_ne_bytes()),
        }
    }

    pub fn for_population(&self) -> SplitMix64 {
        self.stream(POPULATION, 0)
    }

    pub fn for_plan(&self) -> SplitMix64 {
        self.stream(PLAN, 0)
    }

    pub fn for_user(&self, index: u32) -> SplitMix64 {
        self.stream(USER, u64::from(index))
    }

    pub fn for_realtime(&self) -> SplitMix64 {
        self.stream(REALTIME, 0)
    }

    fn stream(&self, tag: u64, index: u64) -> SplitMix64 {
        SplitMix64::new(mix(
            mix(mix(self.seed).wrapping_add(tag)).wrapping_add(index)
        ))
    }
}

fn mix(value: u64) -> u64 {
    finalize(value.wrapping_add(GOLDEN_GAMMA))
}

fn finalize(value: u64) -> u64 {
    let z = (value ^ (value >> 30)).wrapping_mul(MIX_1);
    let z = (z ^ (z >> 27)).wrapping_mul(MIX_2);
    z ^ (z >> 31)
}
