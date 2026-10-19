package com.gijun.fds.contracts.message

import com.gijun.fds.contracts.vo.Scenario
import java.time.Instant

/**
 * `sim.run.started.v1` 페이로드: 봇 실행 명세 (SIM001 §5.3). 발행자: traffic-bot, key: `runId`.
 *
 * 기본값을 덮어쓴 **최종 값 전체**를 싣는다. quality-report 는 이 명세로 같은 seed 의 실행끼리 비교한다.
 *
 * @property runId 봇 실행 1회의 식별자 (UUIDv7)
 * @property t0 실행 시작 시각. 따라잡기는 `t0 − catchUpDays`에서 출발한다 (SIM001 §2.2)
 * @property personas 페르소나별 최종 파라미터와 비율
 * @property scenarioQuantities 시나리오별 주입 수량. 단위는 시나리오마다 다르다 (`SPIKE_10X`는 건, `DRIFT`·`COLD_LARGE`는 명, SIM001 §4.1)
 * @property faultsEnabled 실행 시작 시점에 fake-pg 장애 주입이 하나라도 켜져 있었는가 (SIM001 §6.3)
 */
data class RunStartedV1(
    val runId: String,
    val seed: Long,
    val t0: Instant,
    val catchUpDays: Int,
    val catchUpTps: Int,
    val userCount: Int,
    val personas: List<PersonaSpecV1>,
    val scenarioQuantities: Map<Scenario, Int>,
    val faultsEnabled: Boolean,
    val startedAt: Instant,
)

/**
 * 페르소나 하나의 최종 파라미터 (SIM001 §3.1). 페르소나 이름은 봇의 사정이라 문자열로 싣는다.
 *
 * @property ratioPercent 사용자 중 이 페르소나의 비율 (%). 전체 합은 100
 * @property medianKrw log-normal 금액 분포의 중앙값 (원)
 * @property sigma log-normal 의 σ (ln 단위). 고정 금액 페르소나는 0
 * @property dailyRate 하루 평균 거래 수 (Poisson λ)
 * @property fixedAmountsKrw 고정 금액 페르소나(`SUBSCRIBER`)의 금액 후보. 그 밖에는 비어 있다
 */
data class PersonaSpecV1(
    val persona: String,
    val ratioPercent: Int,
    val medianKrw: Long,
    val sigma: Double,
    val dailyRate: Double,
    val fixedAmountsKrw: List<Long>,
)
