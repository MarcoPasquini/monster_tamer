package it.uni.monstertamer.history.adapter.inbound.messaging

import com.rabbitmq.client.AMQP
import com.rabbitmq.client.Channel
import com.rabbitmq.client.Return
import com.rabbitmq.client.ReturnCallback
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import it.uni.monstertamer.history.application.port.outbound.ClockPort
import it.uni.monstertamer.history.application.port.outbound.EncounterHistoryRepository
import it.uni.monstertamer.history.application.port.outbound.EncounterLockPort
import it.uni.monstertamer.history.application.port.outbound.ProcessedEvent
import it.uni.monstertamer.history.application.port.outbound.ProcessedEventRepository
import it.uni.monstertamer.history.application.usecase.RecordEncounterHistoryUseCase
import it.uni.monstertamer.history.domain.model.EncounterHistoryEntry
import it.uni.monstertamer.history.domain.model.EncounterOutcome
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.IOException
import java.lang.reflect.Proxy
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.UUID
import java.util.concurrent.TimeoutException

class RabbitMqSettlementListenerConfirmTest {
    private enum class PublishBehavior {
        CONFIRM_ACK,
        CONFIRM_NACK,
        CONFIRM_TIMEOUT,
        UNROUTABLE_RETURN,
        PUBLISH_IO_ERROR,
    }

    private data class RecordedPublish(
        val exchange: String,
        val routingKey: String,
        val mandatory: Boolean,
        val properties: AMQP.BasicProperties,
    )

    private class ChannelAudit {
        val events = mutableListOf<String>()
        val publishes = mutableListOf<RecordedPublish>()
        val ackedTags = mutableListOf<Long>()
        val nackedTags = mutableListOf<Pair<Long, Boolean>>()
        var confirmTimeoutPassed: Long? = null
        var publishChannelClosed: Boolean = false
    }

    @Test
    fun `retry publish confirms with broker before acking original delivery`() {
        val meterRegistry = SimpleMeterRegistry()
        val listener = createListener(ConsumeOutcome.RETRYABLE_FAILURE, meterRegistry, maxDeliveryAttempts = 3)
        val audit = ChannelAudit()
        val consumeChannel = createConsumeChannel(audit)
        val publishChannel = createPublishChannel(audit, PublishBehavior.CONFIRM_ACK)

        listener.processDelivery(
            consumeChannel = consumeChannel,
            deliveryTag = 11L,
            properties = AMQP.BasicProperties.Builder().build(),
            body = """{"case":"retry"}""".toByteArray(StandardCharsets.UTF_8),
            publishChannelSupplier = { publishChannel },
        )

        assertEquals(listOf(11L), audit.ackedTags)
        assertTrue(audit.nackedTags.isEmpty())
        assertEquals(250L, audit.confirmTimeoutPassed)
        assertTrue(audit.publishChannelClosed)
        assertEquals(1, audit.publishes.size)
        val publish = audit.publishes.single()
        assertEquals("", publish.exchange)
        assertEquals(QUEUE_NAME, publish.routingKey)
        assertTrue(publish.mandatory)
        assertEquals(1, (publish.properties.headers[RabbitMqSettlementListener.RETRY_COUNT_HEADER] as Number).toInt())
        assertEquals(
            listOf("confirmSelect", "addReturnListener", "basicPublish", "waitForConfirms", "publishClose", "basicAck"),
            audit.events,
        )
    }

    @Test
    fun `dlq publish confirms with broker before acking original delivery for poison and exhausted retries`() {
        val meterRegistry = SimpleMeterRegistry()
        val poisonListener = createListener(ConsumeOutcome.DEAD_LETTER_POISON, meterRegistry, maxDeliveryAttempts = 3)
        val poisonAudit = ChannelAudit()

        poisonListener.processDelivery(
            consumeChannel = createConsumeChannel(poisonAudit),
            deliveryTag = 21L,
            properties = AMQP.BasicProperties.Builder().build(),
            body = """{"case":"poison"}""".toByteArray(StandardCharsets.UTF_8),
            publishChannelSupplier = { createPublishChannel(poisonAudit, PublishBehavior.CONFIRM_ACK) },
        )

        assertEquals(listOf(21L), poisonAudit.ackedTags)
        assertTrue(poisonAudit.nackedTags.isEmpty())
        assertEquals(DLX_NAME, poisonAudit.publishes.single().exchange)
        assertEquals(DLQ_NAME, poisonAudit.publishes.single().routingKey)
        assertTrue(poisonAudit.publishes.single().mandatory)
        assertEquals("poison", poisonAudit.publishes.single().properties.headers[RabbitMqSettlementListener.DEAD_LETTER_REASON_HEADER])
        assertEquals(
            listOf("confirmSelect", "addReturnListener", "basicPublish", "waitForConfirms", "publishClose", "basicAck"),
            poisonAudit.events,
        )
        assertEquals(1.0, meterRegistry.counter("history.consumer.dead_lettered.messages", "reason", "poison").count())

        val exhaustedListener = createListener(ConsumeOutcome.RETRYABLE_FAILURE, meterRegistry, maxDeliveryAttempts = 3)
        val exhaustedAudit = ChannelAudit()
        val propsAtFinalAttempt = AMQP.BasicProperties.Builder()
            .headers(mapOf(RabbitMqSettlementListener.RETRY_COUNT_HEADER to 2))
            .build()

        exhaustedListener.processDelivery(
            consumeChannel = createConsumeChannel(exhaustedAudit),
            deliveryTag = 22L,
            properties = propsAtFinalAttempt,
            body = """{"case":"exhausted"}""".toByteArray(StandardCharsets.UTF_8),
            publishChannelSupplier = { createPublishChannel(exhaustedAudit, PublishBehavior.CONFIRM_ACK) },
        )

        assertEquals(listOf(22L), exhaustedAudit.ackedTags)
        assertTrue(exhaustedAudit.nackedTags.isEmpty())
        assertEquals(DLX_NAME, exhaustedAudit.publishes.single().exchange)
        assertEquals(DLQ_NAME, exhaustedAudit.publishes.single().routingKey)
        assertEquals(
            "retries_exhausted",
            exhaustedAudit.publishes.single().properties.headers[RabbitMqSettlementListener.DEAD_LETTER_REASON_HEADER],
        )
        assertEquals(1.0, meterRegistry.counter("history.consumer.dead_lettered.messages", "reason", "retries_exhausted").count())
    }

    @Test
    fun `negative broker confirm timeout unroutable return and IO failure never ack and requeue on retry and dlq`() {
        val failureModes = listOf(
            PublishBehavior.CONFIRM_NACK,
            PublishBehavior.CONFIRM_TIMEOUT,
            PublishBehavior.UNROUTABLE_RETURN,
            PublishBehavior.PUBLISH_IO_ERROR,
        )

        for (outcome in listOf(ConsumeOutcome.RETRYABLE_FAILURE, ConsumeOutcome.DEAD_LETTER_POISON)) {
            val expectedPath = if (outcome == ConsumeOutcome.RETRYABLE_FAILURE) "retry" else "dlq"
            for (mode in failureModes) {
                val meterRegistry = SimpleMeterRegistry()
                val listener = createListener(outcome, meterRegistry, maxDeliveryAttempts = 3)
                val audit = ChannelAudit()

                listener.processDelivery(
                    consumeChannel = createConsumeChannel(audit),
                    deliveryTag = 33L,
                    properties = AMQP.BasicProperties.Builder().build(),
                    body = """{"mode":"$mode"}""".toByteArray(StandardCharsets.UTF_8),
                    publishChannelSupplier = { createPublishChannel(audit, mode) },
                )

                assertTrue(audit.ackedTags.isEmpty(), "Original delivery must never be acked for $outcome / $mode")
                assertEquals(
                    listOf(33L to true),
                    audit.nackedTags,
                    "Original delivery must be nacked with requeue=true for $outcome / $mode",
                )
                assertTrue(audit.publishChannelClosed, "Publish channel must be closed for $outcome / $mode")
                assertEquals(
                    1.0,
                    meterRegistry.counter("history.consumer.republish.failures", "path", expectedPath).count(),
                )
                assertEquals(
                    0.0,
                    meterRegistry.counter("history.consumer.dead_lettered.messages", "reason", "poison").count(),
                )
            }
        }
    }

    @Test
    fun `fault between confirmed publish and basicAck preserves confirmed publish without nacking or crashing`() {
        for (outcome in listOf(ConsumeOutcome.RETRYABLE_FAILURE, ConsumeOutcome.DEAD_LETTER_POISON)) {
            val expectedPath = if (outcome == ConsumeOutcome.RETRYABLE_FAILURE) "retry" else "dlq"
            val meterRegistry = SimpleMeterRegistry()
            val listener = createListener(outcome, meterRegistry, maxDeliveryAttempts = 3)
            val audit = ChannelAudit()

            listener.processDelivery(
                consumeChannel = createConsumeChannel(audit, failAckWithIo = true),
                deliveryTag = 44L,
                properties = AMQP.BasicProperties.Builder().build(),
                body = """{"case":"ack-fault"}""".toByteArray(StandardCharsets.UTF_8),
                publishChannelSupplier = { createPublishChannel(audit, PublishBehavior.CONFIRM_ACK) },
            )

            assertEquals(1, audit.publishes.size, "Republish must have been confirmed before ack attempt")
            assertTrue(audit.ackedTags.isEmpty(), "basicAck threw IOException and did not complete")
            assertTrue(
                audit.nackedTags.isEmpty(),
                "Must not nack after confirmed publish when basicAck itself fails",
            )
            assertFalse(audit.events.contains("basicNack"))
            assertEquals(
                listOf("confirmSelect", "addReturnListener", "basicPublish", "waitForConfirms", "publishClose", "basicAckFailed"),
                audit.events,
            )
            assertEquals(1.0, meterRegistry.counter("history.consumer.ack.failures", "path", expectedPath).count())
        }
    }

    private fun createListener(
        fixedOutcome: ConsumeOutcome,
        meterRegistry: SimpleMeterRegistry,
        maxDeliveryAttempts: Int,
    ): RabbitMqSettlementListener {
        val dummyUseCase = RecordEncounterHistoryUseCase(
            historyRepository = object : EncounterHistoryRepository {
                override fun insert(entry: EncounterHistoryEntry): EncounterHistoryEntry = error("unused")
                override fun findByEncounterId(encounterId: UUID): EncounterHistoryEntry? = null
                override fun findBySettlementId(settlementId: UUID): EncounterHistoryEntry? = null
                override fun findPageByPlayerId(
                    playerId: UUID,
                    outcome: EncounterOutcome?,
                    limit: Int,
                    offset: Int,
                ): List<EncounterHistoryEntry> = emptyList()

                override fun countByPlayerId(playerId: UUID, outcome: EncounterOutcome?): Long = 0L
            },
            processedEventRepository = object : ProcessedEventRepository {
                override fun findByEventId(eventId: UUID): ProcessedEvent? = null
                override fun record(processedEvent: ProcessedEvent) = Unit
                override fun countByEncounterId(encounterId: UUID): Long = 0L
            },
            encounterLockPort = object : EncounterLockPort {
                override fun acquireEventLock(eventId: UUID) = Unit
                override fun acquireEncounterLock(encounterId: UUID) = Unit
            },
            clockPort = object : ClockPort {
                override fun now(): Instant = Instant.EPOCH
            },
        )
        val stubConsumer = object : EncounterSettlementConsumer(
            parser = EncounterSettlementCompletedV1Parser(com.fasterxml.jackson.databind.ObjectMapper()),
            recordEncounterHistory = dummyUseCase,
            meterRegistry = meterRegistry,
        ) {
            override fun consume(rawJson: String, headerCorrelationId: String?): ConsumeOutcome = fixedOutcome
        }
        return RabbitMqSettlementListener(
            consumer = stubConsumer,
            meterRegistry = meterRegistry,
            consumerEnabled = false,
            host = "localhost",
            port = 5672,
            tlsEnabled = false,
            username = "guest",
            password = "guest",
            virtualHost = "/",
            exchangeName = EXCHANGE_NAME,
            dlxExchangeName = DLX_NAME,
            queueName = QUEUE_NAME,
            dlqName = DLQ_NAME,
            routingKey = ROUTING_KEY,
            prefetchCount = 1,
            maxDeliveryAttempts = maxDeliveryAttempts,
            confirmTimeoutMs = 250L,
            connectTimeoutMs = 1000,
            retryDelayMs = 100L,
        )
    }

    private fun createConsumeChannel(audit: ChannelAudit, failAckWithIo: Boolean = false): Channel =
        Proxy.newProxyInstance(
            Channel::class.java.classLoader,
            arrayOf(Channel::class.java),
        ) { _, method, args ->
            when (method.name) {
                "basicAck" -> {
                    val tag = args[0] as Long
                    if (failAckWithIo) {
                        audit.events.add("basicAckFailed")
                        throw IOException("Simulated broker connection reset before basicAck")
                    }
                    audit.events.add("basicAck")
                    audit.ackedTags.add(tag)
                    null
                }

                "basicNack" -> {
                    val tag = args[0] as Long
                    val requeue = args[2] as Boolean
                    audit.events.add("basicNack")
                    audit.nackedTags.add(tag to requeue)
                    null
                }

                "isOpen" -> true
                else -> throw UnsupportedOperationException("Unexpected consume channel call: ${method.name}")
            }
        } as Channel

    private fun createPublishChannel(audit: ChannelAudit, behavior: PublishBehavior): Channel {
        var open = true
        var returnCallback: ReturnCallback? = null
        return Proxy.newProxyInstance(
            Channel::class.java.classLoader,
            arrayOf(Channel::class.java),
        ) { _, method, args ->
            when (method.name) {
                "confirmSelect" -> {
                    audit.events.add("confirmSelect")
                    null
                }

                "addReturnListener" -> {
                    audit.events.add("addReturnListener")
                    if (args.size == 1 && args[0] is ReturnCallback) {
                        returnCallback = args[0] as ReturnCallback
                    }
                    null
                }

                "basicPublish" -> {
                    audit.events.add("basicPublish")
                    val exchange = args[0] as String
                    val routingKey = args[1] as String
                    val mandatory = args[2] as Boolean
                    val props = args[3] as AMQP.BasicProperties
                    val body = args[4] as ByteArray
                    audit.publishes.add(RecordedPublish(exchange, routingKey, mandatory, props))
                    if (behavior == PublishBehavior.PUBLISH_IO_ERROR) {
                        throw IOException("Simulated broker socket error during basicPublish")
                    }
                    if (behavior == PublishBehavior.UNROUTABLE_RETURN) {
                        returnCallback?.handle(Return(312, "NO_ROUTE", exchange, routingKey, props, body))
                    }
                    null
                }

                "waitForConfirms" -> {
                    audit.events.add("waitForConfirms")
                    audit.confirmTimeoutPassed = args[0] as Long
                    when (behavior) {
                        PublishBehavior.CONFIRM_ACK,
                        PublishBehavior.UNROUTABLE_RETURN,
                        -> true

                        PublishBehavior.CONFIRM_NACK -> false
                        PublishBehavior.CONFIRM_TIMEOUT -> throw TimeoutException("Simulated publisher confirm timeout")
                        PublishBehavior.PUBLISH_IO_ERROR -> error("Should not reach waitForConfirms after publish IO error")
                    }
                }

                "isOpen" -> open
                "close" -> {
                    open = false
                    audit.publishChannelClosed = true
                    audit.events.add("publishClose")
                    null
                }

                else -> throw UnsupportedOperationException("Unexpected publish channel call: ${method.name}")
            }
        } as Channel
    }

    companion object {
        private const val EXCHANGE_NAME = "monster-tamer.events"
        private const val DLX_NAME = "monster-tamer.events.dlq"
        private const val QUEUE_NAME = "history.encounter-settlement.v1"
        private const val DLQ_NAME = "history.encounter-settlement.v1.dlq"
        private const val ROUTING_KEY = "encounter.settlement.completed.v1"
    }
}
