package com.gijun.fds.trafficbot.infrastructure.adapter.inbound.discord

import com.gijun.fds.shared.infrastructure.tracing.TraceIds
import com.gijun.fds.trafficbot.application.dto.command.CarryMessageCommand
import com.gijun.fds.trafficbot.application.dto.result.CarryMessageResult
import com.gijun.fds.trafficbot.application.port.inbound.CarryMessageUseCase
import io.github.oshai.kotlinlogging.KotlinLogging
import io.micrometer.observation.Observation
import io.micrometer.observation.ObservationRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import net.dv8tion.jda.api.events.interaction.command.SlashCommandInteractionEvent
import net.dv8tion.jda.api.hooks.ListenerAdapter
import net.dv8tion.jda.api.interactions.commands.OptionType
import net.dv8tion.jda.api.interactions.commands.build.CommandData
import net.dv8tion.jda.api.interactions.commands.build.Commands
import net.dv8tion.jda.api.interactions.commands.build.OptionData
import org.springframework.stereotype.Component

private val log = KotlinLogging.logger {}

private const val COMMAND_NAME = "carry"
private const val OPTION_MESSAGE = "message"
private const val MAX_MESSAGE_LENGTH = 1800
private const val OBSERVATION_NAME = "sim.discord.command"
private const val NO_TRACE = "-"

@Component
class CarryDiscordAdapter(
    private val carryMessageUseCase: CarryMessageUseCase,
    private val observationRegistry: ObservationRegistry,
) : ListenerAdapter(),
    SlashCommandAdapter,
    AutoCloseable {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override val commandData: CommandData =
        Commands
            .slash(COMMAND_NAME, "메시지를 fake-pg 까지 보냈다가 각 앱이 받은 시각과 traceId 를 붙여 돌려받는다")
            .addOptions(
                OptionData(OptionType.STRING, OPTION_MESSAGE, "보낼 내용", true)
                    .setMaxLength(MAX_MESSAGE_LENGTH),
            )

    override fun onSlashCommandInteraction(event: SlashCommandInteractionEvent) {
        if (event.name != COMMAND_NAME) return

        val message = requireNotNull(event.getOption(OPTION_MESSAGE)?.asString) { "message 는 필수 옵션이다" }
        log.info { "Discord 명령 수신 command=$COMMAND_NAME discordUserId=${event.user.id}" }

        event.deferReply().queue()
        scope.launch {
            val reply = carry(message)
            event.hook
                .editOriginal(reply)
                .setAllowedMentions(emptyList())
                .queue()
        }
    }

    suspend fun carry(message: String): String {
        val observation =
            Observation
                .createNotStarted(OBSERVATION_NAME, observationRegistry)
                .lowCardinalityKeyValue("command", COMMAND_NAME)
                .start()
        val trafficBotTraceId = TraceIds.of(observation)
        return try {
            withContext(TraceIds.coroutineContextOf(observation)) {
                carryTraced(message, observation, trafficBotTraceId)
            }
        } finally {
            observation.stop()
        }
    }

    private suspend fun carryTraced(
        message: String,
        observation: Observation,
        trafficBotTraceId: String?,
    ): String =
        try {
            val result = carryMessageUseCase.carryMessage(CarryMessageCommand(message))
            log.info { "carry 완료 command=$COMMAND_NAME fakePgTraceId=${result.fakePgTraceId}" }
            format(result, trafficBotTraceId)
        } catch (e: CancellationException) {
            observation.error(e)
            throw e
        } catch (e: Exception) {
            observation.error(e)
            log.warn(e) { "carry 실패 command=$COMMAND_NAME" }
            "fake-pg 까지 가지 못했다: ${e::class.simpleName} traceId=${trafficBotTraceId ?: NO_TRACE}"
        }

    private fun format(
        result: CarryMessageResult,
        trafficBotTraceId: String?,
    ): String =
        listOf(
            result.message,
            "traffic-bot : ${result.trafficBotReceivedAt} traceId=${trafficBotTraceId ?: NO_TRACE}",
            "fake-pg : ${result.fakePgReceivedAt} traceId=${result.fakePgTraceId ?: NO_TRACE}",
        ).joinToString("\n")

    override fun close() {
        scope.cancel()
    }
}
