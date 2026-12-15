package it.uni.monstertamer.history

import com.rabbitmq.client.AMQP
import com.rabbitmq.client.BuiltinExchangeType
import com.rabbitmq.client.ConnectionFactory
import com.rabbitmq.client.GetResponse
import io.micrometer.core.instrument.simple.SimpleMeterRegistry
import io.quarkus.narayana.jta.QuarkusTransaction
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.QuarkusTestProfile
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import it.uni.monstertamer.history.adapter.inbound.messaging.ConsumeOutcome
import it.uni.monstertamer.history.adapter.inbound.messaging.EncounterSettlementCompletedV1Parser
import it.uni.monstertamer.history.adapter.inbound.messaging.EncounterSettlementConsumer
import it.uni.monstertamer.history.adapter.inbound.messaging.RabbitMqSettlementListener
import it.uni.monstertamer.history.application.port.outbound.EncounterHistoryRepository
import it.uni.monstertamer.history.application.port.outbound.ProcessedEventRepository
import it.uni.monstertamer.history.domain.model.RewardSummary
import jakarta.inject.Inject
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.testcontainers.rabbitmq.RabbitMQContainer
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger

class RabbitMqBrokerTestResource : QuarkusTestResourceLifecycleManager {
    private var container: RabbitMQContainer? = null

    override fun start(): Map<String, String> {
        val rabbit = RabbitMQContainer("rabbitmq:4.2.9-alpine")
        rabbit.start()
        container = rabbit
        System.setProperty(HOST_PROP, rabbit.host)
        System.setProperty(PORT_PROP, rabbit.amqpPort.toString())
        System.setProperty(USER_PROP, rabbit.adminUsername)
        System.setProperty(PASS_PROP, rabbit.adminPassword)
        return mapOf(
            "history.rabbitmq.consumer-enabled" to "true",
            "history.rabbitmq.host" to rabbit.host,
            "history.rabbitmq.port" to rabbit.amqpPort.toString(),
            "history.rabbitmq.tls-enabled" to "false",
            "history.rabbitmq.username" to rabbit.adminUsername,
            "history.rabbitmq.password" to rabbit.adminPassword,
            "history.rabbitmq.exchange" to EXCHANGE_NAME,
            "history.rabbitmq.dlx-exchange" to DLX_EXCHANGE_NAME,
            "history.rabbitmq.queue" to QUEUE_NAME,
            "history.rabbitmq.dlq" to DLQ_NAME,
            "history.rabbitmq.routing-key" to ROUTING_KEY,
            "history.rabbitmq.max-delivery-attempts" to "3",
            "history.rabbitmq.retry-delay-ms" to "100",
        )
    }

    override fun stop() {
        container?.stop()
        container = null
    }

    companion object {
        const val HOST_PROP = "history.test.rabbitmq.host"
        const val PORT_PROP = "history.test.rabbitmq.port"
        const val USER_PROP = "history.test.rabbitmq.user"
        const val PASS_PROP = "history.test.rabbitmq.pass"
        const val EXCHANGE_NAME = "monster-tamer.events"
        const val DLX_EXCHANGE_NAME = "monster-tamer.events.dlq"
        const val QUEUE_NAME = "history.encounter-settlement.v1"
        const val DLQ_NAME = "history.encounter-settlement.v1.dlq"
        const val ROUTING_KEY = "encounter.settlement.completed.v1"
    }
}

class EncounterHistoryMessagingTestProfile : EncounterHistoryTestProfile() {
    override fun getConfigOverrides(): Map<String, String> =
        super.getConfigOverrides() - "history.rabbitmq.consumer-enabled" - "history.rabbitmq.password"

    override fun testResources(): List<QuarkusTestProfile.TestResourceEntry> =
        listOf(QuarkusTestProfile.TestResourceEntry(RabbitMqBrokerTestResource::class.java))
}

@QuarkusTest
@TestProfile(EncounterHistoryMessagingTestProfile::class)
class EncounterHistoryMessagingTest {
    @Inject
    lateinit var listener: RabbitMqSettlementListener

    @Inject
    lateinit var historyRepository: EncounterHistoryRepository

    @Inject
    lateinit var processedEventRepository: ProcessedEventRepository

    @Inject
    lateinit var parser: EncounterSettlementCompletedV1Parser

    @BeforeEach
    fun awaitConsumerConnected() {
        val deadline = System.currentTimeMillis() + 15_000L
        while (!listener.isReady() && System.currentTimeMillis() < deadline) {
            Thread.sleep(50L)
        }
        assertTrue(listener.isReady(), "RabbitMQ settlement consumer did not become ready in time")
    }

    @Test
    fun `consumes EncounterSettlementCompletedV1 from RabbitMQ handles duplicate deliveries and serves via REST`() {
        val playerId = UUID.randomUUID()
        val token = TestJwtTokens.signedToken(playerId = playerId, scope = "game:read")

        val victoryCmd = TestHistoryFixtures.victoryAcquiredCommand(
            playerId = playerId,
            completedAt = Instant.parse("2026-12-10T15:00:00Z"),
        )
        val defeatCmd = TestHistoryFixtures.defeatCommand(
            playerId = playerId,
            completedAt = Instant.parse("2026-12-10T16:00:00Z"),
        )
        val flightCmd = TestHistoryFixtures.flightCommand(
            playerId = playerId,
            completedAt = Instant.parse("2026-12-10T17:00:00Z"),
            withKnockdownPenalty = true,
        )

        // Publish victory with extra forward-compatible fields, defeat with lostMonsterIds only, and flight
        publishEvent(
            TestHistoryFixtures.toSettlementEventJson(
                command = victoryCmd,
                extraEnvelopeFields = mapOf("futureMeta" to "ignored"),
                extraPayloadFields = mapOf("extraTag" to 42),
            ),
            victoryCmd.correlationId,
        )
        publishEvent(
            TestHistoryFixtures.toSettlementEventJson(
                command = defeatCmd,
                useLostMonsterIdsOnly = true,
            ),
            defeatCmd.correlationId,
        )
        publishEvent(
            TestHistoryFixtures.toSettlementEventJson(command = flightCmd),
            flightCmd.correlationId,
        )

        awaitCondition {
            QuarkusTransaction.requiringNew().call {
                historyRepository.countByPlayerId(playerId, null) == 3L
            }
        }

        // Exact redelivery of same eventId -> acked without duplicating history entry
        publishEvent(
            TestHistoryFixtures.toSettlementEventJson(command = victoryCmd),
            victoryCmd.correlationId,
        )

        // Second event with DIFFERENT eventId for SAME encounterId -> natural encounterId idempotency preserves original entry
        val duplicateEncounterEventId = UUID.randomUUID()
        val forgedDuplicate = victoryCmd.copy(
            eventId = duplicateEncounterEventId,
            rewards = RewardSummary(totalCoins = 999, baseCoins = 999, duplicateBonusCoins = 0),
        )
        publishEvent(
            TestHistoryFixtures.toSettlementEventJson(command = forgedDuplicate),
            forgedDuplicate.correlationId,
        )

        awaitCondition {
            QuarkusTransaction.requiringNew().call {
                processedEventRepository.findByEventId(duplicateEncounterEventId) != null
            }
        }

        // Still exactly 3 entries and original victory retains its immutable 120 coins!
        val totalEntries = QuarkusTransaction.requiringNew().call {
            historyRepository.countByPlayerId(playerId, null)
        }
        assertEquals(3L, totalEntries)

        // Verify via REST endpoints
        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/history/encounters")
            .then()
            .statusCode(200)
            .body("totalCount", equalTo(3))
            .body("entries", hasSize<Any>(3))
            .body("entries[0].encounterId", equalTo(flightCmd.encounterId.toString()))
            .body("entries[1].encounterId", equalTo(defeatCmd.encounterId.toString()))
            .body("entries[1].consequences.lostMonsters", hasSize<Any>(1))
            .body("entries[2].encounterId", equalTo(victoryCmd.encounterId.toString()))
            .body("entries[2].rewards.totalCoins", equalTo(120))

        // Readiness endpoint reports RabbitMQ consumer UP
        given()
            .`when`().get("/q/health/ready")
            .then()
            .statusCode(200)
            .body("status", equalTo("UP"))
    }

    @Test
    fun `dead-letters malformed unsupported version and semantically invalid poison messages to DLQ`() {
        purgeDlq()

        val validFlight = TestHistoryFixtures.flightCommand()
        val poisonPayloads = listOf(
            "{malformed-json",
            TestHistoryFixtures.toSettlementEventJson(validFlight.copy(eventVersion = 2)),
            TestHistoryFixtures.toSettlementEventJson(validFlight.copy(eventType = "encounter.completed.v1")),
            TestHistoryFixtures.toSettlementEventJson(
                command = validFlight,
                extraPayloadFields = mapOf(
                    "rewards" to mapOf(
                        "totalCoins" to 100,
                        "baseCoins" to 100,
                        "duplicateBonusCoins" to 0,
                    ),
                ),
            ),
        )

        poisonPayloads.forEach { payload ->
            publishEvent(payload, "corr-poison-${UUID.randomUUID()}")
        }

        val deadLettered = drainDlq(expectedCount = poisonPayloads.size)
        assertEquals(poisonPayloads.size, deadLettered.size)
    }

    @Test
    fun `bounded retries recover transient failures and dead-letter after exhausting max attempts`() {
        val factory = createConnectionFactory()
        val customExchange = "test.retry.events.${UUID.randomUUID()}"
        val customDlx = "test.retry.dlx.${UUID.randomUUID()}"
        val customQueue = "test.retry.queue.${UUID.randomUUID()}"
        val customDlq = "test.retry.queue.dlq.${UUID.randomUUID()}"
        val routingKey = "encounter.settlement.completed.v1"

        val attempts = AtomicInteger(0)
        val failThreshold = AtomicInteger(2) // fail first 2 attempts, succeed on 3rd

        val controllableConsumer = object : EncounterSettlementConsumer(
            parser = parser,
            recordEncounterHistory = it.uni.monstertamer.history.application.usecase.RecordEncounterHistoryUseCase(
                historyRepository = historyRepository,
                processedEventRepository = processedEventRepository,
                encounterLockPort = object : it.uni.monstertamer.history.application.port.outbound.EncounterLockPort {
                    override fun acquireEventLock(eventId: UUID) = Unit
                    override fun acquireEncounterLock(encounterId: UUID) = Unit
                },
                clockPort = object : it.uni.monstertamer.history.application.port.outbound.ClockPort {
                    override fun now(): Instant = Instant.now()
                },
            ),
            meterRegistry = SimpleMeterRegistry(),
        ) {
            override fun consume(rawJson: String, headerCorrelationId: String?): ConsumeOutcome {
                val current = attempts.incrementAndGet()
                return if (current <= failThreshold.get()) {
                    ConsumeOutcome.RETRYABLE_FAILURE
                } else {
                    ConsumeOutcome.ACK_RECORDED
                }
            }
        }

        val isolatedListener = RabbitMqSettlementListener(
            consumer = controllableConsumer,
            meterRegistry = SimpleMeterRegistry(),
            consumerEnabled = true,
            host = System.getProperty(RabbitMqBrokerTestResource.HOST_PROP),
            port = System.getProperty(RabbitMqBrokerTestResource.PORT_PROP).toInt(),
            tlsEnabled = false,
            username = System.getProperty(RabbitMqBrokerTestResource.USER_PROP),
            password = System.getProperty(RabbitMqBrokerTestResource.PASS_PROP),
            virtualHost = "/",
            exchangeName = customExchange,
            dlxExchangeName = customDlx,
            queueName = customQueue,
            dlqName = customDlq,
            routingKey = routingKey,
            prefetchCount = 1,
            maxDeliveryAttempts = 3,
            confirmTimeoutMs = 5000L,
            connectTimeoutMs = 3000,
            retryDelayMs = 100L,
        )

        try {
            isolatedListener.onStart(io.quarkus.runtime.StartupEvent())
            awaitCondition { isolatedListener.isReady() }

            // 1. Transient failure for 2 attempts then success on attempt 3 -> recovered, DLQ stays empty
            publishTo(factory, customExchange, routingKey, """{"case":"recover"}""")
            awaitCondition { attempts.get() == 3 }
            Thread.sleep(200L)
            factory.newConnection().use { conn ->
                conn.createChannel().use { ch ->
                    assertEquals(null, ch.basicGet(customDlq, true))
                }
            }

            // 2. Always failing beyond maxDeliveryAttempts (3) -> dead-lettered with retry count header
            attempts.set(0)
            failThreshold.set(100)
            publishTo(factory, customExchange, routingKey, """{"case":"exhaust"}""")

            val dlqMsg = awaitSingleFromQueue(factory, customDlq)
            assertNotNull(dlqMsg, "Expected message to be routed to DLQ after exhausting maxDeliveryAttempts")
            assertEquals(3, attempts.get())
            assertEquals(2, (dlqMsg!!.props.headers[RabbitMqSettlementListener.RETRY_COUNT_HEADER] as Number).toInt())

            // 3. Unroutable DLQ triggers mandatory return -> listener requeues without dropping until binding is restored
            factory.newConnection().use { conn ->
                conn.createChannel().use { ch ->
                    ch.queueUnbind(customDlq, customDlx, customDlq)
                }
            }
            attempts.set(0)
            failThreshold.set(100)
            publishTo(factory, customExchange, routingKey, """{"case":"unroutable-dlq-recovery"}""")

            // Wait until consumer has attempted dead-lettering at least once while DLQ was unbound
            awaitCondition { attempts.get() >= 4 }
            factory.newConnection().use { conn ->
                conn.createChannel().use { ch ->
                    assertEquals(null, ch.basicGet(customDlq, true))
                    ch.queueBind(customDlq, customDlx, customDlq)
                }
            }
            val recoveredDlqMsg = awaitSingleFromQueue(factory, customDlq)
            assertNotNull(recoveredDlqMsg, "Requeued message must be confirmed into DLQ once binding is restored")
            assertEquals(
                """{"case":"unroutable-dlq-recovery"}""",
                String(recoveredDlqMsg!!.body, StandardCharsets.UTF_8),
            )
        } finally {
            isolatedListener.shutdown()
            factory.newConnection().use { conn ->
                conn.createChannel().use { ch ->
                    ch.queueDelete(customQueue)
                    ch.queueDelete(customDlq)
                    ch.exchangeDelete(customExchange)
                    ch.exchangeDelete(customDlx)
                }
            }
        }
    }

    @Test
    fun `conflicting eventId reuse over RabbitMQ is dead-lettered without modifying existing history`() {
        purgeDlq()

        val playerId = UUID.randomUUID()
        val original = TestHistoryFixtures.victoryAcquiredCommand(playerId = playerId)
        publishEvent(TestHistoryFixtures.toSettlementEventJson(original), original.correlationId)

        awaitCondition {
            QuarkusTransaction.requiringNew().call {
                historyRepository.findByEncounterId(original.encounterId) != null
            }
        }

        // Conflict 1: same eventId with different encounterId
        val differentEncounter = TestHistoryFixtures.victoryAcquiredCommand(
            eventId = original.eventId,
            playerId = playerId,
        )
        // Conflict 2: same eventId + encounterId + settlementId with modified payload
        val differentPayload = original.copy(
            rewards = RewardSummary(totalCoins = 888, baseCoins = 888, duplicateBonusCoins = 0),
        )

        publishEvent(TestHistoryFixtures.toSettlementEventJson(differentEncounter), "corr-conflict-enc")
        publishEvent(TestHistoryFixtures.toSettlementEventJson(differentPayload), "corr-conflict-payload")

        val deadLettered = drainDlq(expectedCount = 2)
        assertEquals(2, deadLettered.size)
        deadLettered.forEach { msg ->
            assertEquals(
                "poison",
                msg.props.headers[RabbitMqSettlementListener.DEAD_LETTER_REASON_HEADER]?.toString(),
            )
        }

        val preserved = QuarkusTransaction.requiringNew().call {
            historyRepository.findByEncounterId(original.encounterId)
        }
        assertNotNull(preserved)
        assertEquals(120L, preserved!!.rewards.totalCoins)
        assertEquals(
            null,
            QuarkusTransaction.requiringNew().call {
                historyRepository.findByEncounterId(differentEncounter.encounterId)
            },
        )
    }

    private fun publishEvent(body: String, correlationId: String?) {
        publishTo(
            factory = createConnectionFactory(),
            exchange = RabbitMqBrokerTestResource.EXCHANGE_NAME,
            routingKey = RabbitMqBrokerTestResource.ROUTING_KEY,
            body = body,
            correlationId = correlationId,
        )
    }

    private fun publishTo(
        factory: ConnectionFactory,
        exchange: String,
        routingKey: String,
        body: String,
        correlationId: String? = null,
    ) {
        factory.newConnection().use { conn ->
            conn.createChannel().use { ch ->
                ch.exchangeDeclare(exchange, BuiltinExchangeType.TOPIC, true)
                val headers = correlationId?.let { mapOf<String, Any>("X-Correlation-ID" to it) }.orEmpty()
                val props = AMQP.BasicProperties.Builder()
                    .contentType("application/json")
                    .contentEncoding("UTF-8")
                    .deliveryMode(2)
                    .correlationId(correlationId)
                    .headers(headers)
                    .build()
                ch.basicPublish(exchange, routingKey, props, body.toByteArray(StandardCharsets.UTF_8))
            }
        }
    }

    private fun purgeDlq() {
        createConnectionFactory().newConnection().use { conn ->
            conn.createChannel().use { ch ->
                ch.queuePurge(RabbitMqBrokerTestResource.DLQ_NAME)
            }
        }
    }

    private fun drainDlq(expectedCount: Int): List<GetResponse> {
        val collected = mutableListOf<GetResponse>()
        val deadline = System.currentTimeMillis() + 10_000L
        createConnectionFactory().newConnection().use { conn ->
            conn.createChannel().use { ch ->
                while (collected.size < expectedCount && System.currentTimeMillis() < deadline) {
                    val msg = ch.basicGet(RabbitMqBrokerTestResource.DLQ_NAME, true)
                    if (msg != null) {
                        collected.add(msg)
                    } else {
                        Thread.sleep(50L)
                    }
                }
            }
        }
        return collected
    }

    private fun awaitSingleFromQueue(factory: ConnectionFactory, queue: String): GetResponse? {
        val deadline = System.currentTimeMillis() + 10_000L
        factory.newConnection().use { conn ->
            conn.createChannel().use { ch ->
                while (System.currentTimeMillis() < deadline) {
                    val msg = ch.basicGet(queue, true)
                    if (msg != null) {
                        return msg
                    }
                    Thread.sleep(50L)
                }
            }
        }
        return null
    }

    private fun awaitCondition(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 15_000L
        while (!condition() && System.currentTimeMillis() < deadline) {
            Thread.sleep(50L)
        }
        assertTrue(condition(), "Timed out waiting for asynchronous RabbitMQ consumer condition")
    }

    private fun createConnectionFactory(): ConnectionFactory = ConnectionFactory().apply {
        host = System.getProperty(RabbitMqBrokerTestResource.HOST_PROP)
        port = System.getProperty(RabbitMqBrokerTestResource.PORT_PROP).toInt()
        username = System.getProperty(RabbitMqBrokerTestResource.USER_PROP)
        password = System.getProperty(RabbitMqBrokerTestResource.PASS_PROP)
    }
}
