package com.gijun.fds.trafficbot.domain.persona

import com.gijun.fds.contracts.message.PersonaSpecV1

data class PersonaSpecModel(
    val persona: Persona,
    val ratioPercent: Int,
    val medianKrw: Long,
    val sigma: Double,
    val dailyRate: Double,
    val fixedAmountsKrw: List<Long>,
) {
    init {
        require(ratioPercent in 0..100) { "ratioPercent must be in 0..100: $ratioPercent" }
        require(medianKrw >= 100) { "medianKrw must be >= 100: $medianKrw" }
        require(sigma >= 0.0) { "sigma must be >= 0: $sigma" }
        require(dailyRate > 0.0) { "dailyRate must be > 0: $dailyRate" }
        require(fixedAmountsKrw.all { it >= 100 }) { "fixedAmountsKrw must be >= 100: $fixedAmountsKrw" }
    }

    fun toSpecV1(): PersonaSpecV1 =
        PersonaSpecV1(
            persona = persona.name,
            ratioPercent = ratioPercent,
            medianKrw = medianKrw,
            sigma = sigma,
            dailyRate = dailyRate,
            fixedAmountsKrw = fixedAmountsKrw,
        )
}
