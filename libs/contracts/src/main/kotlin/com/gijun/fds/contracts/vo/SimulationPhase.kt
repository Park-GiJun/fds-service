package com.gijun.fds.contracts.vo

/** 봇 실행의 구간 (SIM001 §2.2). 품질 리포트의 기준 구간은 [CATCH_UP], 탐지 지연은 [REALTIME]에서만 잰다. */
enum class SimulationPhase {
    /** 가상 시계가 `T0 − catchUpDays`에서 출발해 벽시계를 따라잡는 구간. seed 로 재현된다 */
    CATCH_UP,

    /** 가상 시계가 벽시계와 같은 구간. 재현 대상이 아니다 */
    REALTIME,
}
