package com.gijun.fds.trafficbot.infrastructure.adapter.inbound.discord

import net.dv8tion.jda.api.hooks.EventListener
import net.dv8tion.jda.api.interactions.commands.build.CommandData

interface SlashCommandAdapter : EventListener {
    val commandData: CommandData
}
