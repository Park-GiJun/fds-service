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
        require(ratioPercent in 0..100) { "ratioPercent 는 0 이상 100 이하여야 한다: $ratioPercent" }
        require(medianKrw >= 100) { "medianKrw 는 100 이상이어야 한다: $medianKrw" }
        require(sigma >= 0.0) { "sigma 는 0 이상이어야 한다: $sigma" }
        require(dailyRate > 0.0) { "dailyRate 는 0 보다 커야 한다: $dailyRate" }
        require(fixedAmountsKrw.all { it >= 100 }) { "fixedAmountsKrw 는 모두 100 이상이어야 한다: $fixedAmountsKrw" }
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
