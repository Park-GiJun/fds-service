package com.gijun.fds.trafficbot.scenario

import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.trafficbot.generation.UserRoster
import com.gijun.fds.trafficbot.generation.nextUniform
import com.gijun.fds.trafficbot.generation.shuffled
import com.gijun.fds.trafficbot.persona.KrwAmounts
import com.gijun.fds.trafficbot.persona.Persona
import com.gijun.fds.trafficbot.run.RunSpec
import java.time.Duration
import java.time.Instant
import kotlin.random.Random

/**
 * seed 로 주입 계획을 만든다 (SIM001 §4.1). 확률 주입을 쓰지 않는다: 시나리오별 표본 수가 흔들리면 recall 신뢰구간이 불안정하다.
 *
 * 난수 소비 순서(DRIFT → COLD_LARGE → SPIKE_10X → LEGIT_BIG_PURCHASE)를 바꾸면 같은 seed 의 계획이 달라진다.
 * 대상 집단이 수량보다 작으면 `IllegalArgumentException`(시작 요청 400)이다. 조용히 줄이면 명세와 실제가 어긋난다.
 */
object ScenarioPlanner {
    /** `SPIKE_10X` 금액 = 최근 최대치 × [8, 15) (§4.1). */
    const val SPIKE_MIN_MULTIPLIER = 8.0
    const val SPIKE_MAX_MULTIPLIER = 15.0

    /** `COLD_LARGE`는 가입 직후 첫 5건 안에서 100만 원 이상 (§4.1). 금액은 100만 ~ 300만 원, 시각은 가입 뒤 3일 안. */
    const val COLD_LARGE_FIRST_TXNS = 5
    private val COLD_LARGE_AFTER_JOIN: Duration = Duration.ofDays(3)
    const val COLD_LARGE_MIN_KRW = 1_000_000L
    private const val COLD_LARGE_MAX_MULTIPLIER = 3.0

    /** `LEGIT_BIG_PURCHASE`는 100만 원 전후 (±10%). */
    const val LEGIT_BIG_PURCHASE_KRW = 1_000_000L
    private const val LEGIT_MIN_MULTIPLIER = 0.9
    private const val LEGIT_MAX_MULTIPLIER = 1.1

    /** DRIFT 대상이 기간 전에 baseline 을 쌓을 시간. 따라잡기가 짧으면 줄어든다. */
    private val DRIFT_WARMUP: Duration = Duration.ofDays(14)

    /**
     * SPIKE·LEGIT 계획 시각의 하한. 자격(n ≥ 10, spanDays ≥ 7) 전이면 SPIKE 가 미뤄지므로,
     * 가장 느린 대상(OFFICE_WORKER 하루 0.7건)도 대부분 자격을 갖출 만큼 뒤에 둔다.
     */
    private val SPIKE_EARLIEST: Duration = Duration.ofDays(21)
    private val LEGIT_EARLIEST: Duration = Duration.ofDays(14)

    /** 계획 시각의 상한 여유. 미뤄진 SPIKE 가 따라잡기 안에서 다음 거래를 만날 시간을 남긴다. */
    private val PLAN_TAIL_MARGIN: Duration = Duration.ofDays(2)

    fun plan(
        spec: RunSpec,
        roster: UserRoster,
        random: Random,
    ): ScenarioPlan {
        val start = spec.catchUpStartAt
        val catchUp = Duration.ofDays(spec.catchUpDays.toLong())
        val existing = (0 until roster.size).filterNot(roster::isNewUser)

        // DRIFT: 처음부터 있는 OFFICE_WORKER 중 전용 집단. 4주가 따라잡기 안에서 끝나게 둔다 (§2.2).
        val driftQuantity = spec.quantityOf(Scenario.DRIFT)
        val driftPool = existing.filter { roster.personaOf(it) == Persona.OFFICE_WORKER }
        requirePool(Scenario.DRIFT, driftQuantity, driftPool.size)
        require(driftQuantity == 0 || catchUp >= DriftWindow.LENGTH) {
            "DRIFT 는 4주가 따라잡기 안에서 끝나야 한다: catchUpDays=${spec.catchUpDays}"
        }
        val driftsByUser =
            pick(random, driftPool, driftQuantity).associateWith {
                val latest = catchUp.minus(DriftWindow.LENGTH)
                DriftWindow(startAt = uniformAt(random, start, minOf(DRIFT_WARMUP, latest), latest))
            }

        // COLD_LARGE: 신규 가입 집단. 가입 직후 100만 원 이상 1건 (첫 5건 안).
        val coldQuantity = spec.quantityOf(Scenario.COLD_LARGE)
        val coldPool = (0 until roster.size).filter(roster::isNewUser)
        requirePool(Scenario.COLD_LARGE, coldQuantity, coldPool.size)
        val catchUpEndMillis = spec.t0.toEpochMilli()
        val coldLargesByUser =
            pick(random, coldPool, coldQuantity).associateWith { userIndex ->
                val joinedAtMillis = roster.joinedAtMillisOf(userIndex)
                val afterJoinMillis = random.nextUniform(0.0, COLD_LARGE_AFTER_JOIN.toMillis().toDouble()).toLong()
                ColdLargeInjection(
                    // 가입은 따라잡기 75% 지점 전이라 보통 여유가 있다. 따라잡기가 아주 짧을 때만 끝 직전으로 당긴다.
                    plannedAt = Instant.ofEpochMilli(minOf(joinedAtMillis + afterJoinMillis, maxOf(joinedAtMillis, catchUpEndMillis - 1))),
                    amount = KrwAmounts.roundToHundred(COLD_LARGE_MIN_KRW * random.nextUniform(1.0, COLD_LARGE_MAX_MULTIPLIER)),
                )
            }

        // SPIKE_10X: 처음부터 있는 STUDENT·OFFICE_WORKER (DRIFT 집단 제외). 가능한 한 서로 다른 사용자에게 1건씩.
        val spikeCandidates =
            existing.filter {
                roster.personaOf(it) in SPIKE_PERSONAS && it !in driftsByUser
            }
        val spikesByUser =
            spread(random, spikeCandidates, spec.quantityOf(Scenario.SPIKE_10X), Scenario.SPIKE_10X) {
                val earliest = minOf(SPIKE_EARLIEST, catchUp)
                SpikeInjection(
                    plannedAt = uniformAt(random, start, earliest, maxOf(earliest, catchUp.minus(PLAN_TAIL_MARGIN))),
                    multiplier = random.nextUniform(SPIKE_MIN_MULTIPLIER, SPIKE_MAX_MULTIPLIER),
                )
            }.mapValues { (_, spikes) -> spikes.sortedBy(SpikeInjection::plannedAt) }

        // LEGIT_BIG_PURCHASE: 처음부터 있는 HIGH_SPENDER. baseline 이 생긴 뒤의 큰 정상 구매.
        val legitCandidates = existing.filter { roster.personaOf(it) == Persona.HIGH_SPENDER }
        val legitPurchasesByUser =
            spread(random, legitCandidates, spec.quantityOf(Scenario.LEGIT_BIG_PURCHASE), Scenario.LEGIT_BIG_PURCHASE) {
                val earliest = minOf(LEGIT_EARLIEST, catchUp)
                LegitPurchaseInjection(
                    plannedAt = uniformAt(random, start, earliest, maxOf(earliest, catchUp.minus(PLAN_TAIL_MARGIN))),
                    amount = legitPurchaseAmount(random),
                )
            }.mapValues { (_, purchases) -> purchases.sortedBy(LegitPurchaseInjection::plannedAt) }

        return ScenarioPlan(
            spikesByUser = spikesByUser,
            legitPurchasesByUser = legitPurchasesByUser,
            driftsByUser = driftsByUser,
            coldLargesByUser = coldLargesByUser,
            spikeCandidates = spikeCandidates,
            legitCandidates = legitCandidates,
        )
    }

    fun spikeMultiplier(random: Random): Double = random.nextUniform(SPIKE_MIN_MULTIPLIER, SPIKE_MAX_MULTIPLIER)

    fun legitPurchaseAmount(random: Random): Long =
        KrwAmounts.roundToHundred(LEGIT_BIG_PURCHASE_KRW * random.nextUniform(LEGIT_MIN_MULTIPLIER, LEGIT_MAX_MULTIPLIER))

    private val SPIKE_PERSONAS = setOf(Persona.STUDENT, Persona.OFFICE_WORKER)

    private fun requirePool(
        scenario: Scenario,
        quantity: Int,
        poolSize: Int,
    ) {
        require(quantity <= poolSize) { "$scenario 대상 집단($poolSize 명)이 수량($quantity 명)보다 작다. userCount 를 늘리거나 수량을 줄인다" }
    }

    private fun pick(
        random: Random,
        pool: List<Int>,
        quantity: Int,
    ): List<Int> {
        val shuffled = random.shuffled(pool.toIntArray())
        return shuffled.take(quantity)
    }

    /** 건 단위 시나리오를 사용자에게 나눈다. 집단보다 수량이 크면 한 바퀴 돌아 같은 사용자에게 더 준다. */
    private fun <T> spread(
        random: Random,
        pool: List<Int>,
        quantity: Int,
        scenario: Scenario,
        injection: () -> T,
    ): Map<Int, List<T>> {
        if (quantity == 0) return emptyMap()
        require(pool.isNotEmpty()) { "$scenario 대상 사용자가 없다. personaMix 나 userCount 를 확인한다" }
        val shuffled = random.shuffled(pool.toIntArray())
        val byUser = linkedMapOf<Int, MutableList<T>>()
        repeat(quantity) { k -> byUser.getOrPut(shuffled[k % shuffled.size]) { mutableListOf() }.add(injection()) }
        return byUser
    }

    private fun uniformAt(
        random: Random,
        start: Instant,
        from: Duration,
        until: Duration,
    ): Instant {
        val offsetMillis = random.nextUniform(from.toMillis().toDouble(), until.toMillis().toDouble()).toLong()
        return start.plusMillis(offsetMillis)
    }
}
