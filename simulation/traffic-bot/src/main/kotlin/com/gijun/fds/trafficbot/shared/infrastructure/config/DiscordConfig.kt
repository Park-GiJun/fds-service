package com.gijun.fds.trafficbot.shared.infrastructure.config

import com.gijun.fds.trafficbot.infrastructure.adapter.inbound.discord.SlashCommandAdapter
import net.dv8tion.jda.api.JDA
import net.dv8tion.jda.api.JDABuilder
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class DiscordConfig {
    @Bean(destroyMethod = "shutdown")
    fun jda(
        properties: DiscordProperties,
        slashCommandAdapters: List<SlashCommandAdapter>,
    ): JDA {
        val jda =
            JDABuilder
                .createLight(properties.token, emptyList())
                .addEventListeners(*slashCommandAdapters.toTypedArray())
                .build()
        try {
            jda.awaitReady()
            val guild =
                checkNotNull(jda.getGuildById(properties.guildId)) {
                    "봇이 초대되지 않은 서버다: guildId=${properties.guildId}"
                }
            guild.updateCommands().addCommands(slashCommandAdapters.map { it.commandData }).complete()
            return jda
        } catch (e: Exception) {
            jda.shutdownNow()
            throw e
        }
    }
}
