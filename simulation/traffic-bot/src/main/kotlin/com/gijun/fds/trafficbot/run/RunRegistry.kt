package com.gijun.fds.trafficbot.run

import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.contracts.vo.SimulationPhase
import com.gijun.fds.trafficbot.DependencyUnavailableException
import com.gijun.fds.trafficbot.InvalidRunRequestException
import com.gijun.fds.trafficbot.RunConflictException
import com.gijun.fds.trafficbot.RunNotFoundException
import com.gijun.fds.trafficbot.clock.SimulationClock
import com.gijun.fds.trafficbot.config.TrafficBotSettings
import com.gijun.fds.trafficbot.generation.ApprovedHistories
import com.gijun.fds.trafficbot.generation.SeedStreams
import com.gijun.fds.trafficbot.generation.TransactionGenerator
import com.gijun.fds.trafficbot.generation.UserRoster
import com.gijun.fds.trafficbot.id.EventIdGenerator
import com.gijun.fds.trafficbot.id.IdempotencyKeyGenerator
import com.gijun.fds.trafficbot.kafka.SimulationEventPublisher
import com.gijun.fds.trafficbot.payment.FakePgClient
import com.gijun.fds.trafficbot.payment.PaymentSender
import com.gijun.fds.trafficbot.scenario.ScenarioPlanner
import io.github.oshai.kotlinlogging.KotlinLogging
import java.time.Clock
import java.time.temporal.ChronoUnit
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withTimeoutOrNull

private val log = KotlinLogging.logger {}

/**
 * 실행 목록과 제어 (SIM001 §5.1). 실행 상태는 메모리에만 둔다. 봇이 재시작하면 같은 seed 로 다시 돌린다.
 *
 * - 동시에 `RUNNING`인 실행은 하나뿐이다 (두 번째 시작은 409).
 * - 따라잡기 구간의 명세는 시작할 때 고정한다. rate 변경과 즉석 주입은 `REALTIME`에서만 받는다 (`CATCH_UP`이면 409).
 */
class RunRegistry(
    private val settings: TrafficBotSettings,
    private val fakePg: FakePgClient,
    private val publisher: SimulationEventPublisher,
    private val wallClock: Clock,
    private val scope: CoroutineScope,
    private val eventIds: EventIdGenerator = EventIdGenerator(wallClock),
) {
    private val sender = PaymentSender(fakePg, settings.retry)
    private val startLock = Mutex()
    private val runs = ConcurrentHashMap<String, Run>()
    private val jobs = ConcurrentHashMap<String, Job>()

    /**
     * 명세를 고정하고 주입 계획을 만든 뒤, fake-pg 장애 상태를 읽어 실행 명세를 발행하고(ack 대기) 첫 결제를 시작한다 (§5.3).
     * 명세 발행이 끝나기 전에는 결제를 보내지 않는다.
     */
    suspend fun startRun(command: StartRunCommand): Run =
        startLock.withLock {
            runs.values.firstOrNull { it.status == RunStatus.RUNNING }?.let {
                throw RunConflictException("이미 진행 중인 실행이 있다: runId=${it.runId}")
            }
            val t0 = wallClock.instant().truncatedTo(ChronoUnit.MILLIS)
            val runId = eventIds.next()
            val spec = invalidAsBadRequest { command.toSpec(settings.defaults, t0) }
            // §4.1: 주입 계획은 트래픽보다 먼저, seed 로 만든 계획 난수열 하나에서 정한다.
            val planRandom = SeedStreams.plan(spec.seed)
            val roster = invalidAsBadRequest { UserRoster.create(spec, planRandom) }
            val plan = invalidAsBadRequest { ScenarioPlanner.plan(spec, roster, planRandom) }
            val generator = TransactionGenerator(spec, roster, plan, IdempotencyKeyGenerator(spec.seed, runId))

            val faults = dependency("fake-pg 장애 주입 상태를 읽지 못했다") { fakePg.getFaults() }
            val startedEvent = spec.toRunStartedV1(runId, faults.anyEnabled, wallClock.instant())
            dependency("실행 명세를 발행하지 못했다") { publisher.publishRunStarted(startedEvent) }

            val clock = SimulationClock(wallClock, spec.catchUpStartAt)
            val run =
                Run(
                    runId = runId,
                    spec = spec,
                    startedEvent = startedEvent,
                    injectionCandidates =
                        mapOf(
                            Scenario.SPIKE_10X to plan.spikeCandidates.size,
                            Scenario.LEGIT_BIG_PURCHASE to plan.legitCandidates.size,
                        ),
                    clock = clock,
                )
            val execution =
                RunExecution(
                    run = run,
                    clock = clock,
                    generator = generator,
                    workflow =
                        PaymentWorkflow(
                            runId = runId,
                            sender = sender,
                            publisher = publisher,
                            histories = ApprovedHistories(spec.userCount, settings.eligibility),
                            counters = run.counters,
                        ),
                    dispatcher = PaymentDispatcher(settings.concurrency, settings.queueCapacity),
                )
            runs[runId] = run
            jobs[runId] = scope.launch { execute(run, execution) }
            log.info {
                "실행 시작 runId=$runId seed=${spec.seed} userCount=${spec.userCount} catchUpDays=${spec.catchUpDays} " +
                    "faultsEnabled=${faults.anyEnabled} spike=${plan.spikeCount} drift=${plan.driftsByUser.size} " +
                    "coldLarge=${plan.coldLargesByUser.size} legit=${plan.legitPurchaseCount}"
            }
            run
        }

    fun getRun(runId: String): Run = runs[runId] ?: throw RunNotFoundException(runId)

    fun updateRate(
        runId: String,
        tps: Int,
    ): Run {
        val run = getRun(runId)
        if (tps < 0) throw InvalidRunRequestException("tps 는 0 이상이어야 한다: $tps")
        requireRealtime(run)
        run.realtimeTps = tps
        log.info { "실시간 rate 변경 runId=$runId tps=$tps" }
        return run
    }

    fun injectScenario(
        runId: String,
        scenario: Scenario,
        count: Int,
    ): Run {
        val run = getRun(runId)
        val candidates =
            run.injectionCandidates[scenario]
                ?: throw InvalidRunRequestException("즉석 주입은 SPIKE_10X, LEGIT_BIG_PURCHASE 만 받는다: $scenario")
        if (count !in 1..MAX_INJECTION_COUNT) throw InvalidRunRequestException("count 는 1 ~ $MAX_INJECTION_COUNT 이어야 한다: $count")
        if (candidates == 0) throw InvalidRunRequestException("$scenario 대상 사용자가 없다")
        requireRealtime(run)
        run.injections.trySend(InjectionRequest(scenario, count))
        log.info { "즉석 주입 요청 runId=$runId scenario=$scenario count=$count" }
        return run
    }

    /** 새 초안 생성을 멈추고, 이미 큐에 들어간 결제를 마저 끝낸다. 오래 걸리면 끊는다. */
    suspend fun stopRun(runId: String): Run {
        val run = getRun(runId)
        run.requestStop()
        val job = jobs[runId] ?: return run
        val drained = withTimeoutOrNull(settings.stopDrainTimeoutMs) { job.join() } != null
        if (!drained) {
            log.warn { "정지 대기 시간 초과, 진행 중인 결제를 끊는다 runId=$runId" }
            job.cancelAndJoin()
        }
        return run
    }

    private suspend fun execute(
        run: Run,
        execution: RunExecution,
    ) {
        val status =
            try {
                execution.execute()
            } catch (e: CancellationException) {
                run.finish(RunStatus.STOPPED)
                throw e
            } catch (e: Exception) {
                log.error(e) { "실행 실패 runId=${run.runId}" }
                RunStatus.FAILED
            }
        run.finish(status)
        log.info { "실행 종료 runId=${run.runId} status=${run.status} counters=${run.counters.snapshot()}" }
    }

    private fun requireRealtime(run: Run) {
        if (run.status != RunStatus.RUNNING) throw RunConflictException("진행 중인 실행이 아니다: runId=${run.runId} status=${run.status}")
        if (run.phase == SimulationPhase.CATCH_UP) {
            throw RunConflictException("따라잡기 중에는 명세를 바꿀 수 없다 (SIM001 §5.1): runId=${run.runId}")
        }
    }

    private inline fun <T> invalidAsBadRequest(block: () -> T): T =
        try {
            block()
        } catch (e: IllegalArgumentException) {
            throw InvalidRunRequestException(e.message ?: "실행 시작 요청이 잘못됐다", e)
        }

    private suspend fun <T> dependency(
        message: String,
        block: suspend () -> T,
    ): T =
        try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            throw DependencyUnavailableException("$message: ${e.message}", e)
        }

    private companion object {
        const val MAX_INJECTION_COUNT = 1_000
    }
}
