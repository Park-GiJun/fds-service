package com.gijun.fds.trafficbot.shared.infrastructure.config

import com.gijun.fds.trafficbot.infrastructure.adapter.outbound.client.fakepg.FakePgHttpClient
import io.netty.channel.ChannelOption
import java.time.Duration
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration
import org.springframework.http.client.reactive.ReactorClientHttpConnector
import org.springframework.web.reactive.function.client.WebClient
import org.springframework.web.reactive.function.client.support.WebClientAdapter
import org.springframework.web.service.invoker.HttpServiceProxyFactory
import reactor.netty.http.client.HttpClient

@Configuration
class FakePgClientConfig {
    @Bean
    fun fakePgHttpClient(
        builder: WebClient.Builder,
        properties: FakePgProperties,
    ): FakePgHttpClient {
        val httpClient =
            HttpClient
                .create()
                .option(ChannelOption.CONNECT_TIMEOUT_MILLIS, properties.connectTimeoutMillis)
                .responseTimeout(Duration.ofMillis(properties.responseTimeoutMillis))
        val webClient =
            builder
                .baseUrl(properties.baseUrl)
                .clientConnector(ReactorClientHttpConnector(httpClient))
                .build()
        return HttpServiceProxyFactory
            .builderFor(WebClientAdapter.create(webClient))
            .build()
            .createClient(FakePgHttpClient::class.java)
    }
}
