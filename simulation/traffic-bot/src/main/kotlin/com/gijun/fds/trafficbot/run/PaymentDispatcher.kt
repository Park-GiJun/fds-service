package com.gijun.fds.trafficbot.run

import com.gijun.fds.trafficbot.generation.PaymentDraft
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

/**
 * 결제를 동시에 보내되 **같은 사용자의 다음 결제는 앞 결제의 최종 결과 뒤에** 보낸다 (SIM001 §2.5).
 *
 * 사용자를 `userIndex % concurrency`로 [concurrency]개 작업자에 나눈다. 작업자는 자기 큐를 한 건씩 순서대로 처리하고,
 * 생성기는 시각순으로 큐에 넣는다. 같은 사용자는 늘 같은 큐에 들어가므로 시각 순서가 그대로 지켜진다.
 * 큐가 차면 생성 쪽이 멈춘다 (메모리 상한).
 */
class PaymentDispatcher(
    private val concurrency: Int,
    private val queueCapacity: Int,
) {
    /**
     * [produce]가 초안을 다 넣고 돌아오면 큐를 닫고, 작업자들이 남은 초안을 마저 처리할 때까지 기다린다.
     * 작업자 하나가 예외로 끝나면 나머지와 [produce]도 취소되고 그 예외가 그대로 올라간다.
     */
    suspend fun dispatchAll(
        workflow: PaymentWorkflow,
        produce: suspend (dispatch: suspend (PaymentDraft) -> Unit) -> Unit,
    ) {
        coroutineScope {
            val lanes = List(concurrency) { Channel<PaymentDraft>(queueCapacity) }
            lanes.forEach { lane ->
                launch {
                    for (draft in lane) workflow.submit(draft)
                }
            }
            try {
                produce { draft -> lanes[draft.userIndex % concurrency].send(draft) }
            } finally {
                lanes.forEach { it.close() }
            }
        }
    }
}
