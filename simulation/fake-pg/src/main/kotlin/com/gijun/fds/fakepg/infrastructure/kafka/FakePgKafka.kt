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

object FakePgKafka {
    const val TOPIC = FdsTopics.TRANSACTION_AUTHORIZED_V1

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
            require(acks == "all") { "fake-pg.kafka.acks 는 all 이어야 한다: $acks" }
            require(enableIdempotence) { "fake-pg.kafka.enable-idempotence 는 true 여야 한다" }
            require(deliveryTimeoutMs >= lingerMs + requestTimeoutMs) {
                "fake-pg.kafka.delivery-timeout-ms($deliveryTimeoutMs) 는 linger-ms + request-timeout-ms 이상이어야 한다"
            }
            require(maxBlockMs > 0) { "fake-pg.kafka.max-block-ms 는 1 이상이어야 한다: $maxBlockMs" }
        }
    }

    fun connect(settings: Settings): Producer<String, String> {
        verifyTopic(settings)
        val producer = KafkaProducer(producerConfig(settings), StringSerializer(), StringSerializer())
        runCatching { producer.partitionsFor(TOPIC) }
            .onFailure { producer.close() }
            .getOrThrow()
        return producer
    }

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

    const val PRODUCER_NAME = "fake-pg"
}
