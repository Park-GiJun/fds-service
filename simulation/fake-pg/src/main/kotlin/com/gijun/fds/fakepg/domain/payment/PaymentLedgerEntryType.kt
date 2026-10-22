package com.gijun.fds.fakepg.domain.payment

/** 원장 기록 종류 (SIM001 §6.1). DB 에는 이름 그대로 `VARCHAR`로 저장한다. */
enum class PaymentLedgerEntryType {
    /** 승인 판정, `txnId` 발급. 아직 발행 ack 를 받지 못했다. */
    AUTHORIZED,

    /** 거절 판정. 이벤트 없음, `txnId` 없음. */
    DECLINED,

    /** 발행 ack 를 받았다. */
    PUBLISHED,
}
