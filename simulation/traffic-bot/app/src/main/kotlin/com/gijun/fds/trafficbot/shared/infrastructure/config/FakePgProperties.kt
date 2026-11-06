package com.gijun.fds.trafficbot.shared.infrastructure.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties("sim.fake-pg")
data class FakePgProperties(
    val baseUrl: String,
    val connectTimeoutMillis: Int,
    val responseTimeoutMillis: Long,
) {
    init {
        require(baseUrl.startsWith("http://") || baseUrl.startsWith("https://")) {
            "sim.fake-pg.base-url 은 http:// 또는 https:// 로 시작해야 한다: $baseUrl"
        }
        require(connectTimeoutMillis > 0) { "sim.fake-pg.connect-timeout-millis 는 1 이상이어야 한다: $connectTimeoutMillis" }
        require(responseTimeoutMillis > 0) { "sim.fake-pg.response-timeout-millis 는 1 이상이어야 한다: $responseTimeoutMillis" }
    }
}
