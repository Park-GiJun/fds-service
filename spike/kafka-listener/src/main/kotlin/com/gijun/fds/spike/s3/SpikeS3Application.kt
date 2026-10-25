package com.gijun.fds.spike.s3

import com.gijun.fds.shared.application.port.outbound.TransactionPort
import com.gijun.fds.shared.infrastructure.kafka.RequiredTopics
import com.gijun.fds.shared.infrastructure.persistence.instant
import io.github.oshai.kotlinlogging.KotlinLogging
import java.time.Instant
import kotlin.random.Random
import kotlin.system.exitProcess
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.apache.kafka.clients.consumer.ConsumerRecord
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.r2dbc.insert
import org.springframework.boot.ApplicationRunner
import org.springframework.boot.autoconfigure.SpringBootApplication
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty
import org.springframework.boot.runApplication
import org.springframework.context.annotation.Bean
import org.springframework.kafka.annotation.KafkaListener
import org.springframework.kafka.config.KafkaListenerEndpointRegistry
import org.springframework.kafka.core.KafkaTemplate
import org.springframework.kafka.listener.AbstractMessageListenerContainer
import org.springframework.kafka.support.Acknowledgment
import org.springframework.stereotype.Component

private val log = KotlinLogging.logger {}

const val SPIKE_TOPIC = "spike.s3.listener.v1"
const val SPIKE_PARTITIONS = 2
const val KEY_COUNT = 100
const val SEQ_PER_KEY = 50

@SpringBootApplication
class SpikeS3Application {
    @Bean
    fun requiredTopics(): RequiredTopics = RequiredTopics(mapOf(SPIKE_TOPIC to SPIKE_PARTITIONS))

    @Bean
    fun containerReport(registry: KafkaListenerEndpointRegistry) =
        ApplicationRunner {
            registry.listenerContainers.forEach { container ->
                val properties = container.containerProperties
                val children =
                    (container as? org.springframework.kafka.listener.ConcurrentMessageListenerContainer<*, *>)
                        ?.containers
                        ?.map { (it as AbstractMessageListenerContainer<*, *>).containerProperties.isAsyncAcks }
                log.info {
                    "S3 컨테이너 id=${container.listenerId} ackMode=${properties.ackMode} asyncAcks=${properties.isAsyncAcks} 자식 asyncAcks=$children"
                }
            }
        }
}

fun main(args: Array<String>) {
    runApplication<SpikeS3Application>(*args)
}

object SpikeEventTable : Table("spike_event") {
    val id = long("id").autoIncrement()
    val mode = varchar("mode", 32)
    val recordKey = varchar("record_key", 16)
    val seq = integer("seq")
    val partitionNo = integer("partition_no")
    val recordOffset = long("record_offset")
    val threadName = varchar("thread_name", 128)
    val startedAt = instant("started_at")

    override val primaryKey = PrimaryKey(id)
}

@Component
@ConditionalOnProperty(name = ["spike.mode"], havingValue = "produce")
class SpikeProducer(
    private val template: KafkaTemplate<String, String>,
) : ApplicationRunner {
    override fun run(args: org.springframework.boot.ApplicationArguments) {
        val random = Random(seed = 3)
        val next = IntArray(KEY_COUNT) { 1 }
        var remaining = KEY_COUNT * SEQ_PER_KEY
        while (remaining > 0) {
            val key = random.nextInt(KEY_COUNT)
            if (next[key] > SEQ_PER_KEY) continue
            template.send(SPIKE_TOPIC, keyOf(key), next[key].toString())
            next[key]++
            remaining--
        }
        template.flush()
        log.info { "S3 발행 완료 ${KEY_COUNT * SEQ_PER_KEY}건" }
        exitProcess(0)
    }

    private fun keyOf(index: Int) = "k%03d".format(index)
}

@Component
@ConditionalOnProperty(name = ["spike.mode"], havingValue = "suspend")
class SuspendListener(
    private val transactions: TransactionPort,
) {
    @KafkaListener(topics = [SPIKE_TOPIC], groupId = "spike-s3-suspend")
    suspend fun onRecord(
        record: ConsumerRecord<String, String>,
        ack: Acknowledgment,
    ) {
        val startedAt = Instant.now()
        delay(Random.nextLong(0, 4))
        record(transactions, "suspend", record, startedAt)
        ack.acknowledge()
    }
}

@Component
@ConditionalOnProperty(name = ["spike.mode"], havingValue = "blocking")
class BlockingListener(
    private val transactions: TransactionPort,
) {
    @KafkaListener(topics = [SPIKE_TOPIC], groupId = "spike-s3-blocking")
    fun onRecord(
        record: ConsumerRecord<String, String>,
        ack: Acknowledgment,
    ) {
        runBlocking {
            val startedAt = Instant.now()
            delay(Random.nextLong(0, 4))
            record(transactions, "blocking", record, startedAt)
        }
        ack.acknowledge()
    }
}

private suspend fun record(
    transactions: TransactionPort,
    mode: String,
    record: ConsumerRecord<String, String>,
    startedAt: Instant,
) {
    transactions.write {
        SpikeEventTable.insert {
            it[SpikeEventTable.mode] = mode
            it[recordKey] = record.key()
            it[seq] = record.value().toInt()
            it[partitionNo] = record.partition()
            it[recordOffset] = record.offset()
            it[threadName] = Thread.currentThread().name
            it[SpikeEventTable.startedAt] = startedAt
        }
    }
}
