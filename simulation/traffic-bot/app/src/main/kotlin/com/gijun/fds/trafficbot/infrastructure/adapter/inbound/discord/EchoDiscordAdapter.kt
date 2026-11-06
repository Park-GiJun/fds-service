package com.gijun.fds.trafficbot.infrastructure.adapter.inbound.discord

import com.gijun.fds.trafficbot.application.dto.command.EchoMessageCommand
import com.gijun.fds.trafficbot.application.port.inbound.EchoMessageUseCase
import io.github.oshai.kotlinlogging.KotlinLogging
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import net.dv8tion.jda.api.interactions.commands.OptionType
import net.dv8tion.jda.api.interactions.commands.build.CommandData
import net.dv8tion.jda.api.interactions.commands.build.Commands
import net.dv8tion.jda.api.interactions.commands.build.OptionData
import org.springframework.stereotype.Component

private val log = KotlinLogging.logger {}

private const val COMMAND_NAME = "echo"
private const val OPTION_MESSAGE = "message"
private const val MAX_MESSAGE_LENGTH = 2000

@Component
class EchoDiscordAdapter(
    private val echoMessageUseCase: EchoMessageUseCase,
) : ListenerAdapter(),
    SlashCommandAdapter,
    AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val commandData: CommandData =
        Commands
            .slash(COMMAND_NAME, "입력한 내용을 그대로 돌려준다")
            .addOptions(
                OptionData(OptionType.STRING, OPTION_MESSAGE, "돌려받을 내용", true)
                    .setMaxLength(MAX_MESSAGE_LENGTH),
            )

    override fun onSlashCommandInteraction(event: SlashCommandInteractionEvent) {
        if (event.name != COMMAND_NAME) return

        val message = requireNotNull(event.getOption(OPTION_MESSAGE)?.asString) { "message 는 필수 옵션이다" }
        log.info { "Discord 명령 수신 command=$COMMAND_NAME discordUserId=${event.user.id}" }

        event.deferReply().queue()
        scope.launch {
            val result = echoMessageUseCase.echoMessage(EchoMessageCommand(message))
            event.hook
                .editOriginal(result.message)
                .setAllowedMentions(emptyList())
                .queue()
        }
    }

    override fun close() {
        scope.cancel()
    }
}
