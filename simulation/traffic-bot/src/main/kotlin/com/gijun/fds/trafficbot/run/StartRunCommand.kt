package com.gijun.fds.trafficbot.run

import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.trafficbot.config.TrafficBotSettings.RunDefaults
import com.gijun.fds.trafficbot.persona.Persona
import com.gijun.fds.trafficbot.persona.PersonaParameters
import java.time.Instant

/**
 * 실행 시작 요청 (SIM001 §5.1). `null`인 값은 HOCON 기본값을 쓴다. 비율·수량은 준 키만 덮어쓴다.
 */
data class StartRunCommand(
    val seed: Long? = null,
    val userCount: Int? = null,
    val personaMix: Map<Persona, Int>? = null,
    val personas: Map<Persona, PersonaOverride>? = null,
    val scenarioQuantities: Map<Scenario, Int>? = null,
    val catchUpTps: Int? = null,
    val catchUpDays: Int? = null,
    val realtimeTps: Int? = null,
    val stopAfterCatchUp: Boolean? = null,
) {
    /** 페르소나 파라미터 일부 덮어쓰기. */
    data class PersonaOverride(
        val medianKrw: Long? = null,
        val sigma: Double? = null,
        val dailyRate: Double? = null,
        val fixedAmountsKrw: List<Long>? = null,
    )

    /** 기본값과 합쳐 최종 명세를 만든다. 값이 잘못됐으면 `IllegalArgumentException`. */
    fun toSpec(
        defaults: RunDefaults,
        t0: Instant,
    ): RunSpec =
        RunSpec(
            seed = seed ?: defaults.seed,
            t0 = t0,
            userCount = userCount ?: defaults.userCount,
            newUserPercent = defaults.newUserPercent,
            catchUpDays = catchUpDays ?: defaults.catchUpDays,
            catchUpTps = catchUpTps ?: defaults.catchUpTps,
            realtimeTps = realtimeTps ?: defaults.realtimeTps,
            personaMix = defaults.personaMix + personaMix.orEmpty(),
            personas =
                defaults.personas.mapValues { (persona, base) ->
                    val override = personas?.get(persona) ?: return@mapValues base
                    PersonaParameters(
                        medianKrw = override.medianKrw ?: base.medianKrw,
                        sigma = override.sigma ?: base.sigma,
                        dailyRate = override.dailyRate ?: base.dailyRate,
                        fixedAmountsKrw = override.fixedAmountsKrw ?: base.fixedAmountsKrw,
                    )
                },
            scenarioQuantities = defaults.scenarioQuantities + scenarioQuantities.orEmpty(),
            stopAfterCatchUp = stopAfterCatchUp ?: false,
        )
}
