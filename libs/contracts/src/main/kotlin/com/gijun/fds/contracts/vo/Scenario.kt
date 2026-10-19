package com.gijun.fds.contracts.vo

/**
 * 봇이 거래를 만드는 패턴 (F001 §9). 정답(`sim.ground-truth.recorded.v1`)과 실행 명세에 이름 그대로 나간다.
 *
 * 목록과 기대 결과의 정본은 F001 §9 다. 시나리오를 추가하는 것은 필드 추가가 아니라 값 추가이므로,
 * 읽는 쪽(quality-report)이 모르는 값을 만나도 깨지지 않는지 먼저 확인한다.
 */
enum class Scenario(
    /** 이 시나리오로 만든 거래를 FDS 가 이상으로 잡아야 하는가. */
    val isExpectedAnomaly: Boolean,
) {
    NORMAL(false),
    SPIKE_10X(true),
    DRIFT(false),
    COLD_LARGE(true),
    LEGIT_BIG_PURCHASE(false),
}
