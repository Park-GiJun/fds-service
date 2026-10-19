package com.gijun.fds.trafficbot.run

import com.gijun.fds.contracts.message.PersonaSpecV1
import com.gijun.fds.contracts.message.RunStartedV1
import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.trafficbot.persona.Persona
import com.gijun.fds.trafficbot.persona.PersonaParameters
import java.time.Duration
import java.time.Instant

/**
 * 실행 1회의 최종 명세: 시작 요청이 덮어쓴 값과 기본값을 합친 것 (SIM001 §3.2, §5.3). 시작 뒤로는 바뀌지 않는다.
 * 따라잡기 구간의 거래열은 이 값만으로 정해진다 (§2.3).
 *
 * @property t0 실행 시작 시각. 따라잡기는 `t0 − catchUpDays`에서 출발한다
 * @property stopAfterCatchUp 따라잡기가 끝나면 실시간 구간 없이 실행을 마친다 (`COMPLETED`). 품질 실행용
 */
data class RunSpec(
    val seed: Long,
    val t0: Instant,
    val userCount: Int,
    val newUserPercent: Int,
    val catchUpDays: Int,
    val catchUpTps: Int,
    val realtimeTps: Int,
    val personaMix: Map<Persona, Int>,
    val personas: Map<Persona, PersonaParameters>,
    val scenarioQuantities: Map<Scenario, Int>,
    val stopAfterCatchUp: Boolean,
) {
    init {
        require(userCount in 1..MAX_USERS) { "userCount 는 1 ~ $MAX_USERS 이어야 한다 (userId 형식 u_%06d): $userCount" }
        require(newUserPercent in 0..PERCENT) { "newUserPercent 는 0 ~ 100 이어야 한다: $newUserPercent" }
        require(catchUpDays >= 1) { "catchUpDays 는 1 이상이어야 한다: $catchUpDays" }
        require(catchUpTps >= 1) { "catchUpTps 는 1 이상이어야 한다: $catchUpTps" }
        require(realtimeTps >= 0) { "realtimeTps 는 0 이상이어야 한다: $realtimeTps" }
        require(personaMix.keys == Persona.entries.toSet()) { "personaMix 에는 모든 페르소나가 있어야 한다: ${personaMix.keys}" }
        require(personaMix.values.all { it >= 0 }) { "personaMix 비율은 0 이상이어야 한다: $personaMix" }
        require(personaMix.values.sum() == PERCENT) { "personaMix 비율 합은 100 이어야 한다: ${personaMix.values.sum()}" }
        require(personas.keys == Persona.entries.toSet()) { "personas 에는 모든 페르소나가 있어야 한다: ${personas.keys}" }
        require(Scenario.NORMAL !in scenarioQuantities) { "NORMAL 은 나머지 전부라 수량을 정하지 않는다" }
        require(scenarioQuantities.values.all { it >= 0 }) { "시나리오 수량은 0 이상이어야 한다: $scenarioQuantities" }
    }

    val catchUpStartAt: Instant get() = t0.minus(Duration.ofDays(catchUpDays.toLong()))

    fun quantityOf(scenario: Scenario): Int = scenarioQuantities[scenario] ?: 0

    /** 실행 명세 이벤트 (§5.3). 덮어쓴 값을 포함한 최종 값 전체를 싣는다. */
    fun toRunStartedV1(
        runId: String,
        faultsEnabled: Boolean,
        startedAt: Instant,
    ): RunStartedV1 =
        RunStartedV1(
            runId = runId,
            seed = seed,
            t0 = t0,
            catchUpDays = catchUpDays,
            catchUpTps = catchUpTps,
            userCount = userCount,
            personas =
                Persona.entries.map { persona ->
                    val parameters = personas.getValue(persona)
                    PersonaSpecV1(
                        persona = persona.name,
                        ratioPercent = personaMix.getValue(persona),
                        medianKrw = parameters.medianKrw,
                        sigma = parameters.sigma,
                        dailyRate = parameters.dailyRate,
                        fixedAmountsKrw = parameters.fixedAmountsKrw,
                    )
                },
            scenarioQuantities = scenarioQuantities,
            faultsEnabled = faultsEnabled,
            startedAt = startedAt,
        )

    private companion object {
        const val MAX_USERS = 999_999
        const val PERCENT = 100
    }
}
