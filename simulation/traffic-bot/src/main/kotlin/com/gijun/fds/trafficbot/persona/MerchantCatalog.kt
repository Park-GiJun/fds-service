package com.gijun.fds.trafficbot.persona

import kotlin.random.Random

/**
 * 페르소나별 가맹점·MCC 가중치 (SIM001 §3.1). 탐지에는 쓰지 않고 거래를 그럴듯하게 만드는 데만 쓴다.
 * `merchantId`는 naming §10 의 `m_<4자리>`다. MCC 마다 100개 가맹점 번호대를 둔다.
 */
object MerchantCatalog {
    private data class Category(
        val mcc: String,
        val weight: Int,
        val merchantBase: Int,
    )

    private val categoriesByPersona: Map<Persona, List<Category>> =
        mapOf(
            Persona.STUDENT to
                listOf(
                    Category(mcc = "5814", weight = 40, merchantBase = 0), // 패스트푸드
                    Category(mcc = "5411", weight = 25, merchantBase = 100), // 편의점·마트
                    Category(mcc = "5942", weight = 15, merchantBase = 200), // 서점
                    Category(mcc = "4111", weight = 20, merchantBase = 300), // 대중교통
                ),
            Persona.OFFICE_WORKER to
                listOf(
                    Category(mcc = "5812", weight = 40, merchantBase = 400), // 음식점
                    Category(mcc = "5411", weight = 25, merchantBase = 100),
                    Category(mcc = "5541", weight = 15, merchantBase = 500), // 주유소
                    Category(mcc = "4121", weight = 20, merchantBase = 600), // 택시
                ),
            Persona.HIGH_SPENDER to
                listOf(
                    Category(mcc = "5311", weight = 35, merchantBase = 700), // 백화점
                    Category(mcc = "5812", weight = 30, merchantBase = 400),
                    Category(mcc = "5732", weight = 20, merchantBase = 800), // 전자제품
                    Category(mcc = "4511", weight = 15, merchantBase = 900), // 항공
                ),
            Persona.SUBSCRIBER to
                listOf(
                    Category(mcc = "4899", weight = 60, merchantBase = 1000), // 방송·스트리밍
                    Category(mcc = "5815", weight = 40, merchantBase = 1100), // 디지털 콘텐츠
                ),
        )

    private const val MERCHANTS_PER_CATEGORY = 100

    /** 온라인 결제 비율 (%). 정기결제는 전부 온라인이다. */
    private val onlinePercentByPersona: Map<Persona, Int> =
        mapOf(
            Persona.STUDENT to 30,
            Persona.OFFICE_WORKER to 40,
            Persona.HIGH_SPENDER to 50,
            Persona.SUBSCRIBER to 100,
        )

    data class Pick(
        val merchantId: String,
        val mcc: String,
        val channel: String,
    )

    /** 난수 소비 횟수가 페르소나와 상관없이 늘 3번이다. 재현성 때문에 소비 횟수를 분기에 따라 바꾸지 않는다 (SIM001 §2.3). */
    fun pick(
        persona: Persona,
        random: Random,
    ): Pick {
        val categories = categoriesByPersona.getValue(persona)
        val category = weightedPick(categories, random.nextInt(categories.sumOf { it.weight }))
        val merchantNumber = category.merchantBase + random.nextInt(MERCHANTS_PER_CATEGORY)
        val isOnline = random.nextInt(PERCENT) < onlinePercentByPersona.getValue(persona)
        return Pick(
            merchantId = "m_%04d".format(merchantNumber),
            mcc = category.mcc,
            channel = if (isOnline) "ONLINE" else "OFFLINE",
        )
    }

    private fun weightedPick(
        categories: List<Category>,
        roll: Int,
    ): Category {
        var remaining = roll
        for (category in categories) {
            if (remaining < category.weight) return category
            remaining -= category.weight
        }
        error("가중치 합보다 큰 값을 뽑았다: roll=$roll")
    }

    private const val PERCENT = 100
}
