package com.gijun.fds.trafficbot.generation

import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.contracts.vo.SimulationPhase
import com.gijun.fds.trafficbot.clock.SimulationClock
import com.gijun.fds.trafficbot.id.IdempotencyKeyGenerator
import com.gijun.fds.trafficbot.persona.KrwAmounts
import com.gijun.fds.trafficbot.persona.MerchantCatalog
import com.gijun.fds.trafficbot.persona.PersonaParameters
import com.gijun.fds.trafficbot.run.RunSpec
import com.gijun.fds.trafficbot.scenario.ScenarioPlan
import com.gijun.fds.trafficbot.scenario.ScenarioPlanner
import com.gijun.fds.trafficbot.scenario.SpikeInjection
import java.time.Duration
import java.time.Instant
import java.util.PriorityQueue
import kotlin.random.Random

/**
 * 결제 초안 생성기 (SIM001 §2.2 · §3 · §4.1). 실행의 발행 루프 하나만 부른다 (스레드 안전하지 않다).
 *
 * 거래는 두 갈래에서 나온다.
 * - **자연 거래**: 사용자마다 Poisson 도착(지수 간격)으로 만든다. `DRIFT` 기간이면 금액을 올린다.
 * - **계획 거래**: 주입 계획의 `SPIKE_10X`·`LEGIT_BIG_PURCHASE`·`COLD_LARGE`를 계획 시각에 1건씩 더 만든다.
 *   기존 거래를 바꾸는 방식이면 계획 시각 뒤에 그 사용자 거래가 없을 때(따라잡기 끝 무렵) 수량이 모자란다.
 *
 * **따라잡기 구간 재현성** (§2.3):
 * - 사용자마다 독립 난수열(`SeedStreams.user`)이 도착 간격·금액·가맹점을 정한다. 결제 응답 순서나 동시성과 무관하다.
 * - 두 갈래를 `(시각, userIndex, 갈래)` 순서로 합쳐 시각순 한 줄로 내보낸다.
 * - 모든 시각은 `t0 − catchUpDays` 기준 상대값으로 정해지므로, `t0`가 달라도 상대 시각은 같다.
 * - 거래마다 소비하는 난수 개수가 시나리오와 상관없이 같다 (금액 1회 + 가맹점 3회).
 *
 * 메모리: 사용자마다 다음 거래 시각, 순번, 카드 끝자리, (정기결제면) 고정 금액만 둔다. 계획 거래는 몇백 건이다.
 */
class TransactionGenerator(
    private val spec: RunSpec,
    private val roster: UserRoster,
    private val plan: ScenarioPlan,
    private val keys: IdempotencyKeyGenerator,
) {
    private val userCount = roster.size
    private val userRandoms = Array(userCount) { SeedStreams.user(spec.seed, it) }
    private val cardLast4 = IntArray(userCount)
    private val fixedAmounts = arrayOfNulls<LongArray>(userCount)
    private val nextAtMillis = LongArray(userCount)
    private val ordinals = LongArray(userCount)
    private val coldLargeDone = BooleanArray(userCount)
    private val naturalQueue = PriorityQueue(userCount, compareBy<Int>({ nextAtMillis[it] }, { it }))
    private val plannedQueue = PriorityQueue(compareBy<PlannedTransaction>({ it.atMillis }, { it.userIndex }, { it.order }))
    private val realtimeRandom = SeedStreams.realtime(spec.seed)
    private val maxDailyRate = spec.personas.values.maxOf(PersonaParameters::dailyRate)

    init {
        for (userIndex in 0 until userCount) {
            val random = userRandoms[userIndex]
            cardLast4[userIndex] = random.nextInt(CARD_LAST4_BOUND)
            val parameters = parametersOf(userIndex)
            if (parameters.isFixedAmount) fixedAmounts[userIndex] = chooseFixedAmounts(parameters, random)
            nextAtMillis[userIndex] = roster.joinedAtMillisOf(userIndex) + interArrivalMillis(parameters, random)
            naturalQueue.add(userIndex)
        }
        var order = 0
        plan.spikesByUser.forEach { (userIndex, spikes) ->
            spikes.forEach { plannedQueue.add(PlannedTransaction.Spike(it.plannedAt.toEpochMilli(), userIndex, order++, it)) }
        }
        plan.legitPurchasesByUser.forEach { (userIndex, purchases) ->
            purchases.forEach { plannedQueue.add(PlannedTransaction.Legit(it.plannedAt.toEpochMilli(), userIndex, order++, it.amount)) }
        }
        plan.coldLargesByUser.forEach { (userIndex, cold) ->
            plannedQueue.add(PlannedTransaction.ColdLarge(cold.plannedAt.toEpochMilli(), userIndex, order++, cold.amount))
        }
    }

    /**
     * 따라잡기 구간의 다음 초안. 다음 거래 시각이 벽시계에 닿으면 시계를 `REALTIME`으로 바꾸고 `null`을 돌려준다.
     * 벽시계에 닿은 그 거래는 버린다 (따라잡기 거래로 보내면 미래 `approvedAt`이 될 수 있다).
     */
    fun nextCatchUp(clock: SimulationClock): PaymentDraft? {
        while (true) {
            val natural = checkNotNull(naturalQueue.peek()) { "사용자가 한 명 이상이어야 한다" }
            val planned = plannedQueue.peek()
            val isPlannedFirst =
                planned != null &&
                    (planned.atMillis < nextAtMillis[natural] || (planned.atMillis == nextAtMillis[natural] && planned.userIndex < natural))
            val eventAt = Instant.ofEpochMilli(if (isPlannedFirst) checkNotNull(planned).atMillis else nextAtMillis[natural])
            if (!clock.advanceTo(eventAt)) return null

            if (!isPlannedFirst) {
                naturalQueue.poll()
                val draft = naturalDraft(natural, eventAt, SimulationPhase.CATCH_UP)
                nextAtMillis[natural] += interArrivalMillis(parametersOf(natural), userRandoms[natural])
                naturalQueue.add(natural)
                return draft
            }
            plannedQueue.poll()
            val draft = plannedDraft(checkNotNull(planned), eventAt) ?: continue
            return draft
        }
    }

    /**
     * 실시간 구간 초안 1건. 사용자는 실시간 난수열로 고르되 페르소나 하루 빈도에 비례하게 고른다 (거절 표본 추출).
     * 재현 대상이 아니다 (§2.3).
     */
    fun nextRealtime(at: Instant): PaymentDraft {
        val atMillis = at.toEpochMilli()
        while (true) {
            val userIndex = realtimeRandom.nextInt(userCount)
            if (roster.joinedAtMillisOf(userIndex) > atMillis) continue
            if (realtimeRandom.nextDouble() * maxDailyRate < parametersOf(userIndex).dailyRate) {
                return naturalDraft(userIndex, at, SimulationPhase.REALTIME)
            }
        }
    }

    /** 실시간 즉석 주입 1건 (§5.1). 대상 집단에서 무작위로 고른다. */
    fun nextInjection(
        scenario: Scenario,
        at: Instant,
    ): PaymentDraft {
        val candidates =
            when (scenario) {
                Scenario.SPIKE_10X -> plan.spikeCandidates
                Scenario.LEGIT_BIG_PURCHASE -> plan.legitCandidates
                Scenario.NORMAL, Scenario.DRIFT, Scenario.COLD_LARGE -> throw IllegalArgumentException("즉석 주입할 수 없는 시나리오다: $scenario")
            }
        require(candidates.isNotEmpty()) { "$scenario 대상 사용자가 없다" }
        val userIndex = candidates[realtimeRandom.nextInt(candidates.size)]
        val draft = draftFor(userIndex, at, SimulationPhase.REALTIME)
        return if (scenario == Scenario.SPIKE_10X) {
            draft.copy(armedSpikes = listOf(SpikeInjection(at, ScenarioPlanner.spikeMultiplier(realtimeRandom))))
        } else {
            draft.copy(amount = ScenarioPlanner.legitPurchaseAmount(realtimeRandom), scenario = Scenario.LEGIT_BIG_PURCHASE)
        }
    }

    /** 자연 거래. 신규 사용자가 COLD_LARGE 전에 4건을 채웠으면 5번째를 COLD_LARGE 로 바꾼다. 그 밖에는 DRIFT 기간이면 금액을 올린다. */
    private fun naturalDraft(
        userIndex: Int,
        eventAt: Instant,
        phase: SimulationPhase,
    ): PaymentDraft {
        val draft = draftFor(userIndex, eventAt, phase)
        val coldLarge = plan.coldLargesByUser[userIndex]
        if (coldLarge != null && !coldLargeDone[userIndex] && draft.ordinal == LAST_COLD_LARGE_ORDINAL) {
            coldLargeDone[userIndex] = true
            return draft.copy(amount = coldLarge.amount, scenario = Scenario.COLD_LARGE)
        }
        return draft
    }

    /** 계획 거래. 이미 5번째 자연 거래로 대신한 COLD_LARGE 면 `null`(건너뜀). */
    private fun plannedDraft(
        planned: PlannedTransaction,
        eventAt: Instant,
    ): PaymentDraft? {
        val userIndex = planned.userIndex
        return when (planned) {
            is PlannedTransaction.Spike -> {
                // 금액은 작업자가 자격을 보고 정한다. 자격이 없으면 이 거래는 NORMAL 로 나가고 SPIKE 는 미뤄진다.
                draftFor(userIndex, eventAt, SimulationPhase.CATCH_UP).copy(armedSpikes = listOf(planned.spike))
            }

            is PlannedTransaction.Legit -> {
                draftFor(userIndex, eventAt, SimulationPhase.CATCH_UP).copy(amount = planned.amount, scenario = Scenario.LEGIT_BIG_PURCHASE)
            }

            is PlannedTransaction.ColdLarge -> {
                if (coldLargeDone[userIndex]) return null
                coldLargeDone[userIndex] = true
                draftFor(userIndex, eventAt, SimulationPhase.CATCH_UP).copy(amount = planned.amount, scenario = Scenario.COLD_LARGE)
            }
        }
    }

    private fun draftFor(
        userIndex: Int,
        eventAt: Instant,
        phase: SimulationPhase,
    ): PaymentDraft {
        val random = userRandoms[userIndex]
        val persona = roster.personaOf(userIndex)
        val ordinal = ordinals[userIndex]++
        // 난수 소비 순서 고정: 금액 → 가맹점(3회). 시나리오가 금액을 바꿔도 뽑기는 한다.
        val rawAmount = rawAmount(userIndex, random)
        val merchant = MerchantCatalog.pick(persona, random)
        val drift = plan.driftsByUser[userIndex]
        val amount = KrwAmounts.roundToHundred(rawAmount * (drift?.multiplierAt(eventAt) ?: 1.0))
        return PaymentDraft(
            userIndex = userIndex,
            userId = UserRoster.userIdOf(userIndex),
            ordinal = ordinal,
            eventAt = eventAt,
            phase = phase,
            amount = amount,
            scenario = if (drift?.isInWindow(eventAt) == true) Scenario.DRIFT else Scenario.NORMAL,
            armedSpikes = emptyList(),
            merchantId = merchant.merchantId,
            mcc = merchant.mcc,
            channel = merchant.channel,
            country = COUNTRY,
            cardMasked = "****-****-****-%04d".format(cardLast4[userIndex]),
            idempotencyKey = keys.keyOf(userIndex, ordinal),
        )
    }

    /** 금액 원값 (반올림 전). log-normal: `exp(ln(median) + σ·Z)`. 고정 금액 페르소나는 자기 금액 중 하나. */
    private fun rawAmount(
        userIndex: Int,
        random: Random,
    ): Double {
        val fixed = fixedAmounts[userIndex]
        if (fixed != null) return fixed[random.nextInt(fixed.size)].toDouble()
        val parameters = parametersOf(userIndex)
        return StrictMath.exp(StrictMath.log(parameters.medianKrw.toDouble()) + parameters.sigma * random.nextStandardNormal())
    }

    private fun parametersOf(userIndex: Int): PersonaParameters = spec.personas.getValue(roster.personaOf(userIndex))

    private fun chooseFixedAmounts(
        parameters: PersonaParameters,
        random: Random,
    ): LongArray {
        val candidates = parameters.fixedAmountsKrw.distinct()
        val kinds = minOf(candidates.size, PersonaParameters.MIN_FIXED_KINDS + random.nextInt(2))
        val order = random.shuffled(IntArray(candidates.size) { it })
        return LongArray(kinds) { candidates[order[it]] }
    }

    private fun interArrivalMillis(
        parameters: PersonaParameters,
        random: Random,
    ): Long = maxOf(1L, (random.nextExponential(parameters.dailyRate) * DAY_MILLIS).toLong())

    /** 계획 시각에 1건 더 만드는 거래. [order]는 같은 시각·같은 사용자일 때의 결정적 순서다. */
    private sealed interface PlannedTransaction {
        val atMillis: Long
        val userIndex: Int
        val order: Int

        data class Spike(
            override val atMillis: Long,
            override val userIndex: Int,
            override val order: Int,
            val spike: SpikeInjection,
        ) : PlannedTransaction

        data class Legit(
            override val atMillis: Long,
            override val userIndex: Int,
            override val order: Int,
            val amount: Long,
        ) : PlannedTransaction

        data class ColdLarge(
            override val atMillis: Long,
            override val userIndex: Int,
            override val order: Int,
            val amount: Long,
        ) : PlannedTransaction
    }

    private companion object {
        val DAY_MILLIS = Duration.ofDays(1).toMillis().toDouble()
        const val CARD_LAST4_BOUND = 10_000
        const val COUNTRY = "KR"

        /** COLD_LARGE 는 첫 5건 안 (0부터 세어 4번째까지, SIM001 §4.1). */
        const val LAST_COLD_LARGE_ORDINAL = ScenarioPlanner.COLD_LARGE_FIRST_TXNS - 1L
    }
}
