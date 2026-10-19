package com.gijun.fds.trafficbot.config

import com.gijun.fds.contracts.vo.Scenario
import com.gijun.fds.trafficbot.generation.EligibilityRule
import com.gijun.fds.trafficbot.persona.Persona
import com.gijun.fds.trafficbot.persona.PersonaParameters
import io.ktor.server.config.ApplicationConfig
import java.util.Properties
import org.apache.kafka.clients.producer.ProducerConfig
import org.apache.kafka.common.serialization.StringSerializer

/**
 * traffic-bot 설정 (HOCON `sim.*`, SIM001 §2.7 · §3.2). Config Server 에 붙지 않으므로 Kafka 설정도 여기에 둔다 (ADR-0002).
 * 접속 주소는 환경변수에서만 받고 기본값이 없다. 없으면 기동이 실패하는 것이 정상이다.
 *
 * @property concurrency 동시에 진행하는 결제 요청 수. 사용자를 이 수만큼의 순차 작업자로 나눈다 (§2.5)
 * @property queueCapacity 작업자 하나에 쌓아 두는 결제 초안 수. 작게 둬서 메모리를 아낀다
 * @property stopDrainTimeoutMs 정지 요청 뒤 진행 중인 결제를 마저 끝내기를 기다리는 시간
 */
data class TrafficBotSettings(
    val port: Int,
    val defaults: RunDefaults,
    val concurrency: Int,
    val queueCapacity: Int,
    val eligibility: EligibilityRule,
    val stopDrainTimeoutMs: Long,
    val fakePg: FakePgSettings,
    val retry: RetrySettings,
    val kafka: KafkaSettings,
) {
    init {
        require(concurrency > 0) { "sim.concurrency 는 1 이상이어야 한다: $concurrency" }
        require(queueCapacity > 0) { "sim.queue-capacity 는 1 이상이어야 한다: $queueCapacity" }
        require(stopDrainTimeoutMs > 0) { "sim.stop-drain-timeout-ms 는 0 보다 커야 한다: $stopDrainTimeoutMs" }
    }

    /**
     * 실행 시작 요청이 비워 둔 값의 기본값. 덮어쓴 결과 전체가 실행 명세에 남는다 (§3.2, §5.3).
     *
     * @property newUserPercent 따라잡기 중간에 "신규 가입"으로 등장하는 사용자 비율 (%, SIM001 §3.1)
     */
    data class RunDefaults(
        val seed: Long,
        val userCount: Int,
        val newUserPercent: Int,
        val catchUpDays: Int,
        val catchUpTps: Int,
        val realtimeTps: Int,
        val personaMix: Map<Persona, Int>,
        val personas: Map<Persona, PersonaParameters>,
        val scenarioQuantities: Map<Scenario, Int>,
    )

    /** fake-pg 결제 API (SIM001 §6.1). 시간은 전부 ms. */
    data class FakePgSettings(
        val baseUrl: String,
        val connectTimeoutMs: Long,
        val requestTimeoutMs: Long,
    )

    /**
     * fake-pg 503·타임아웃·연결 실패의 재시도 (SIM001 §6.1). 재시도는 같은 `Idempotency-Key`로 한다.
     *
     * @property maxAttempts 첫 시도를 포함한 최대 시도 수
     */
    data class RetrySettings(
        val maxAttempts: Int,
        val initialBackoffMs: Long,
        val maxBackoffMs: Long,
    ) {
        init {
            require(maxAttempts >= 1) { "sim.retry.max-attempts 는 1 이상이어야 한다: $maxAttempts" }
            require(initialBackoffMs >= 0 && maxBackoffMs >= initialBackoffMs) { "재시도 백오프 범위가 잘못됐다" }
        }
    }

    data class KafkaSettings(
        val bootstrapServers: String,
        val clientId: String,
        val maxBlockMs: Int,
        val requestTimeoutMs: Int,
        val deliveryTimeoutMs: Int,
    ) {
        /** acks·idempotence·직렬화는 고정값이다. 바꾸면 정답 전달 보장이 달라진다 (overview §6). */
        fun toProperties(): Properties =
            Properties().apply {
                put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers)
                put(ProducerConfig.CLIENT_ID_CONFIG, clientId)
                put(ProducerConfig.ACKS_CONFIG, "all")
                put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true)
                put(ProducerConfig.KEY_SERIALIZER_CLASS_CONFIG, StringSerializer::class.java.name)
                put(ProducerConfig.VALUE_SERIALIZER_CLASS_CONFIG, StringSerializer::class.java.name)
                put(ProducerConfig.MAX_BLOCK_MS_CONFIG, maxBlockMs)
                put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, requestTimeoutMs)
                put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, deliveryTimeoutMs)
            }
    }

    companion object {
        fun from(config: ApplicationConfig): TrafficBotSettings {
            fun string(path: String): String = config.property(path).getString()

            fun int(path: String): Int = string(path).toInt()

            fun long(path: String): Long = string(path).toLong()

            fun double(path: String): Double = string(path).toDouble()

            return TrafficBotSettings(
                port = int("ktor.deployment.port"),
                defaults =
                    RunDefaults(
                        seed = long("sim.seed"),
                        userCount = int("sim.user-count"),
                        newUserPercent = int("sim.new-user-percent"),
                        catchUpDays = int("sim.clock.catch-up-days"),
                        catchUpTps = int("sim.clock.catch-up-tps"),
                        realtimeTps = int("sim.realtime-tps"),
                        personaMix = Persona.entries.associateWith { int("sim.persona-mix.${it.configKey}") },
                        personas =
                            Persona.entries.associateWith { persona ->
                                val prefix = "sim.personas.${persona.configKey}"
                                PersonaParameters(
                                    medianKrw = long("$prefix.median-krw"),
                                    sigma = double("$prefix.sigma"),
                                    dailyRate = double("$prefix.daily-rate"),
                                    fixedAmountsKrw =
                                        config
                                            .propertyOrNull("$prefix.fixed-amounts-krw")
                                            ?.getList()
                                            ?.map(String::toLong)
                                            .orEmpty(),
                                )
                            },
                        scenarioQuantities =
                            SCENARIO_KEYS.mapValues { (_, key) -> int("sim.scenarios.$key") },
                    ),
                concurrency = int("sim.concurrency"),
                queueCapacity = int("sim.queue-capacity"),
                eligibility =
                    EligibilityRule(
                        minSamples = int("sim.eligibility.min-samples"),
                        minSpanDays = int("sim.eligibility.min-span-days"),
                        windowDays = int("sim.eligibility.window-days"),
                    ),
                stopDrainTimeoutMs = long("sim.stop-drain-timeout-ms"),
                fakePg =
                    FakePgSettings(
                        baseUrl = string("sim.fake-pg.base-url"),
                        connectTimeoutMs = long("sim.fake-pg.connect-timeout-ms"),
                        requestTimeoutMs = long("sim.fake-pg.request-timeout-ms"),
                    ),
                retry =
                    RetrySettings(
                        maxAttempts = int("sim.retry.max-attempts"),
                        initialBackoffMs = long("sim.retry.initial-backoff-ms"),
                        maxBackoffMs = long("sim.retry.max-backoff-ms"),
                    ),
                kafka =
                    KafkaSettings(
                        bootstrapServers = string("sim.kafka.bootstrap-servers"),
                        clientId = string("sim.kafka.client-id"),
                        maxBlockMs = int("sim.kafka.max-block-ms"),
                        requestTimeoutMs = int("sim.kafka.request-timeout-ms"),
                        deliveryTimeoutMs = int("sim.kafka.delivery-timeout-ms"),
                    ),
            )
        }

        /** 주입 수량을 설정할 수 있는 시나리오와 HOCON 키 (`sim.scenarios.<key>`). `NORMAL`은 나머지 전부라 수량이 없다. */
        val SCENARIO_KEYS: Map<Scenario, String> =
            mapOf(
                Scenario.SPIKE_10X to "spike-10x",
                Scenario.DRIFT to "drift",
                Scenario.COLD_LARGE to "cold-large",
                Scenario.LEGIT_BIG_PURCHASE to "legit-big-purchase",
            )
    }
}
