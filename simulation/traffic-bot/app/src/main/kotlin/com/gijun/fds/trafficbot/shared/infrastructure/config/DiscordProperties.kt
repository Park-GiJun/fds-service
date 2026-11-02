package com.gijun.fds.trafficbot.shared.infrastructure.config

import org.springframework.boot.context.properties.ConfigurationProperties

@ConfigurationProperties("sim.discord")
data class DiscordProperties(
    val token: String,
    val guildId: Long,
) {
    init {
        require(token.isNotBlank()) { "sim.discord.token 은 비어 있으면 안 된다" }
    }

    override fun toString(): String = "DiscordProperties(guildId=$guildId)"
}
