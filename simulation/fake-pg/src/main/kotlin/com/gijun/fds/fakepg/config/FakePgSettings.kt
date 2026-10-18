package com.gijun.fds.fakepg.config

import io.ktor.server.config.ApplicationConfig
import java.util.Properties
import org.apache.kafka.clients.producer.ProducerConfig

/**
 * fake-pg 설정 (HOCON, application.conf). Config Server 에 붙지 않으므로 Kafka 설정도 여기에 둔다 (ADR-0002).
 * 시크릿과 접속 주소는 환경변수에서만 받고 기본값이 없다. 없으면 기동이 실패하는 것이 정상이다.
 */
data class FakePgSettings(
    val port: Int,
    val db: DbSettings,
    val kafka: KafkaSettings,
) {
    data class DbSettings(
        val url: String,
        val username: String,
        val password: String,
        val poolSize: Int,
    )

    data class KafkaSettings(
        val bootstrapServers: String,
        val clientId: String,
        val maxBlockMs: Int,
        val requestTimeoutMs: Int,
        val deliveryTimeoutMs: Int,
    ) {
        /** acks·idempotence·직렬화는 고정값이다. 바꾸면 FDS 와의 전달 보장이 달라진다 (overview §6). */
        fun toProperties(): Properties =
            Properties().apply {
                put(ProducerConfig.BOOTSTRAP_SERVERS_CONFIG, bootstrapServers)
                put(ProducerConfig.CLIENT_ID_CONFIG, clientId)
                put(ProducerConfig.ACKS_CONFIG, "all")
                put(ProducerConfig.ENABLE_IDEMPOTENCE_CONFIG, true)
                put(ProducerConfig.MAX_BLOCK_MS_CONFIG, maxBlockMs)
                put(ProducerConfig.REQUEST_TIMEOUT_MS_CONFIG, requestTimeoutMs)
                put(ProducerConfig.DELIVERY_TIMEOUT_MS_CONFIG, deliveryTimeoutMs)
            }
    }

    companion object {
        fun from(config: ApplicationConfig): FakePgSettings =
            FakePgSettings(
                port = config.property("ktor.deployment.port").getString().toInt(),
                db =
                    DbSettings(
                        url = config.property("fake-pg.db.url").getString(),
                        username = config.property("fake-pg.db.username").getString(),
                        password = config.property("fake-pg.db.password").getString(),
                        poolSize = config.property("fake-pg.db.pool-size").getString().toInt(),
                    ),
                kafka =
                    KafkaSettings(
                        bootstrapServers = config.property("fake-pg.kafka.bootstrap-servers").getString(),
                        clientId = config.property("fake-pg.kafka.client-id").getString(),
                        maxBlockMs = config.property("fake-pg.kafka.max-block-ms").getString().toInt(),
                        requestTimeoutMs = config.property("fake-pg.kafka.request-timeout-ms").getString().toInt(),
                        deliveryTimeoutMs = config.property("fake-pg.kafka.delivery-timeout-ms").getString().toInt(),
                    ),
            )
    }
}
