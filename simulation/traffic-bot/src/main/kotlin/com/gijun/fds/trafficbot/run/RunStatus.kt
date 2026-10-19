package com.gijun.fds.trafficbot.run

/** 실행 상태. `RUNNING`인 실행은 동시에 하나뿐이다 (SIM001 §5.1). */
enum class RunStatus {
    RUNNING,

    /** 정지 요청으로 끝났다. */
    STOPPED,

    /** `stopAfterCatchUp` 실행이 따라잡기를 마쳤다. */
    COMPLETED,

    /** 봇 버그나 정답 발행 실패로 끝났다. 정답이 빠진 채 계속 보내면 리포트가 왜곡되므로 멈춘다. */
    FAILED,
}
