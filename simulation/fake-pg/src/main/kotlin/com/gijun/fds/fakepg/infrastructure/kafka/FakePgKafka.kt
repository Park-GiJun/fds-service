package com.gijun.fds.fakepg.infrastructure.kafka

import com.gijun.fds.contracts.FdsTopics
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import org.apache.kafka.clients.admin.Admin
import org.apache.kafka.clients.admin.AdminClientConfig
import org.apache.kafka.clients.producer.KafkaProducer
import org.apache.kafka.clients.producer.Producer
import org.apache.kafka.clients.producer.ProducerConfig
import org.apache.kafka.common.errors.UnknownTopicOrPartitionException
import org.apache.kafka.common.serialization.StringSerializer

/**
 * fake-pg 의 Kafka producer 생성. spring-kafka 없이 순수 kafka-clients 를 쓰고, 설정은 HOCON `fake-pg.kafka.*`에서 받는다 (ADR-0002).
 *
 * 브로커는 토픽 자동 생성이 켜져 있어서, 없는 토픽에 producer 가 메타데이터를 요청하면 파티션 1개짜리 토픽이 조용히 생긴다.
 * 그래서 producer 를 만들기 **전에** 토픽을 만들지 않는 Admin 으로 존재와 파티션 수를 확인한다 (CLAUDE.md 인프라).
 */
object FakePgKafka {
    /** fake-pg 가 발행하는 유일한 토픽. */
    const val TOPIC = FdsTopics.TRANSACTION_AUTHORIZED_V1

    /** 접속·발행 설정. 값은 HOCON `fake-pg.kafka.*`이고, 브로커 주소는 환경변수에서만 온다. */
    data class Settings(
        val bootstrapServers: String,
        val acks: String,
        val enableIdempotence: Boolean,
        val lingerMs: Int,
        val requestTimeoutMs: Int,
        val deliveryTimeoutMs: Int,
        val maxBlockMs: Int,
    ) {
        init {
            require(bootstrapServers.isNotBlank()) { "fake-pg.kafka.bootstrap-servers 가 비어 있다" }
            // 승인 응답(200)은 발행 ack 뒤에 나간다 (SIM001 §6.1). 리더만 받은 ack 로는 그 약속을 지킬 수 없다.
            require(acks == "all") { "fake-pg.kafka.acks 는 all 이어야 한다: $acks" }
            require(enableIdempotence) { "fake-pg.kafka.enable-idempotence 는 true 여야 한다" }
            // kafka-clients 가 생성할 때 거부하는 조합을 설정을 읽는 시점에 막는다.
            require(deliveryTimeoutMs >= lingerMs + requestTimeoutMs) {
                "fake-pg.kafka.delivery-timeout-ms($deliveryTimeoutMs) 는 linger-ms + request-timeout-ms 이상이어야 한다"
            }
            require(maxBlockMs > 0) { "fake-pg.kafka.max-block-ms 는 1 이상이어야 한다: $maxBlockMs" }
        }
    }

    /**
     * 토픽을 확인하고 producer 를 만든 뒤 메타데이터를 미리 받는다. 브로커가 없거나 토픽이 맞지 않으면 여기서 실패해 기동이 멈춘다.
     * 미리 받지 않으면 첫 `send()`가 요청 처리 중에 메타데이터를 기다리며 스레드를 막는다.
     *
     * 기동 스레드에서 불리므로 블로킹 호출을 허용한다.
     */
    fun connect(settings: Settings): Producer<String, String> {
        verifyTopic(settings)
        val producer = KafkaProducer(producerConfig(settings), StringSerializer(), StringSerializer())
        runCatching { producer.partitionsFor(TOPIC) }
            .onFailure { producer.close() }
            .getOrThrow()
        return producer
    }

    /** 실제 파티션 수가 [FdsTopics.PARTITIONS]와 같은지 본다. 다르면 사용자 순서가 깨지므로 기동을 멈춘다 (ADR-0008). */
    fun requirePartitions(
        topic: String,
        actual: Int,
    ) {
        val expected = checkNotNull(FdsTopics.PARTITIONS[topic]) { "FdsTopics.PARTITIONS 에 없는 토픽이다: $topic" }
        check(actual == expected) { "토픽 $topic 의 파티션 수가 $actual 이다. $expected 이어야 한다 (create-topics.sh)" }
    }

    private fun verifyTopic(settings: Settings) {
        val adminConfig: Map<String, Any> =
            mapOf(
                AdminClientConfig.BOOTSTRAP_SERVERS_CONFIG to settings.bootstrapServers,
                AdminClientConfig.REQUEST_TIMEOUT_MS_CONFIG to settings.requestTimeoutMs,
                AdminClientConfig.DEFAULT_API_TIMEOUT_MS_CONFIG to settings.requestTimeoutMs,
            )
        Admin.create(adminConfig).use { admin ->
            val description =
                try {
                    admin
                        .describeTopics(listOf(TOPIC))
                        .allTopicNames()
                        .get(settings.requestTimeoutMs.toLong(), TimeUnit.MILLISECONDS)
                        .getValue(TOPIC)
                } catch (e: ExecutionException) {
                    if (e.cause is UnknownTopicOrPartitionException) {
                        throw IllegalStateException("토픽 $TOPIC 이 없다. infra/kafka/create-topics.sh 를 먼저 실행한다", e)
                    }
                    throw e
                }
            requirePartitions(TOPIC, description.partitions().size)
        }
    }

    private fun producerConfig(settings: Settings): Map<String, Any> =
        mapOf(
            ProducerConfig.BOOTSTRAP_SERVERS_CONFIG to settings.bootstrapServers,
            ProducerConfig.CLIENT_ID_CONFIG to PRODUCER_NAME,
            ProducerConfig.ACKS_CONFIG to settings.acks,
            ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG to settings.enableIdempotence,
            ProducerConfig.LINGER_MS_CONFIG to settings.lingerMs,
            ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG to settings.requestTimeoutMs,
            ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG to settings.deliveryTimeoutMs,
            ProducerConfig.MAX_BLOCK_MS_CONFIG to settings.maxBlockMs,
        )

    /** envelope 의 `producer`이자 Kafka client.id. */
    const val PRODUCER_NAME = "fake-pg"
}
