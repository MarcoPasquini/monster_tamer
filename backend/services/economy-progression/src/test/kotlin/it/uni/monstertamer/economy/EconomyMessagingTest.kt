package it.uni.monstertamer.economy

import com.fasterxml.jackson.databind.ObjectMapper
import com.rabbitmq.client.BuiltinExchangeType
import com.rabbitmq.client.ConnectionFactory
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.QuarkusTestProfile
import io.quarkus.test.junit.TestProfile
import it.uni.monstertamer.economy.adapter.outbound.messaging.EncounterSettlementContractMapper
import it.uni.monstertamer.economy.adapter.outbound.messaging.RabbitMqSettlementAdapter
import it.uni.monstertamer.economy.application.port.outbound.AcquisitionOutcome
import it.uni.monstertamer.economy.application.port.outbound.CollectionConsequenceResult
import it.uni.monstertamer.economy.application.port.outbound.EncounterCompletedCommand
import it.uni.monstertamer.economy.application.port.outbound.EncounterSettlementRepository
import it.uni.monstertamer.economy.application.usecase.RelaySettlementOutboxUseCase
import it.uni.monstertamer.economy.application.usecase.SettlementRelayOutcome
import jakarta.inject.Inject
import jakarta.persistence.EntityManager
import jakarta.transaction.Transactional
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.testcontainers.rabbitmq.RabbitMQContainer
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.UUID

class EconomyRabbitMqTestResource : QuarkusTestResourceLifecycleManager {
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
            "economy.rabbitmq.host" to rabbit.host,
            "economy.rabbitmq.port" to rabbit.amqpPort.toString(),
            "economy.rabbitmq.tls-enabled" to "false",
            "economy.rabbitmq.username" to rabbit.adminUsername,
            "economy.rabbitmq.password" to rabbit.adminPassword,
        )
    }

    override fun stop() {
        container?.stop()
        container = null
    }

    companion object {
        const val HOST_PROP = "economy.test.rabbitmq.host"
        const val PORT_PROP = "economy.test.rabbitmq.port"
        const val USER_PROP = "economy.test.rabbitmq.user"
        const val PASS_PROP = "economy.test.rabbitmq.pass"
        const val EXCHANGE_NAME = "monster-tamer.events"
    }
}

class EconomyMessagingTestProfile : EconomyTestProfile() {
    override fun getConfigOverrides(): Map<String, String> =
        super.getConfigOverrides() - "economy.rabbitmq.password"

    override fun testResources(): List<QuarkusTestProfile.TestResourceEntry> =
        super.testResources() + QuarkusTestProfile.TestResourceEntry(EconomyRabbitMqTestResource::class.java)
}

@QuarkusTest
@TestProfile(EconomyMessagingTestProfile::class)
class EconomyMessagingTest {
    @Inject
    lateinit var rabbitMq: RabbitMqSettlementAdapter

    @Inject
    lateinit var contractMapper: EncounterSettlementContractMapper

    @Inject
    lateinit var settlementRepository: EncounterSettlementRepository

    @Inject
    lateinit var relayOutbox: RelaySettlementOutboxUseCase

    @Inject
    lateinit var objectMapper: ObjectMapper

    @Inject
    lateinit var entityManager: EntityManager

    @BeforeEach
    @Transactional
    fun cleanSettlements() {
        entityManager.createNativeQuery("DELETE FROM economy_progression.economy_outbox_events").executeUpdate()
        entityManager.createNativeQuery("DELETE FROM economy_progression.settlement_processed_events").executeUpdate()
        entityManager.createNativeQuery("DELETE FROM economy_progression.encounter_settlements").executeUpdate()
        entityManager.createNativeQuery("DELETE FROM economy_progression.wallet_transactions").executeUpdate()
    }

    @Test
    fun `consumer deduplicates by encounter and final outbox reaches history queue once`() {
        rabbitMq.consumeNext()
        val factory = connectionFactory()
        val command = SettlementTestFixtures.command()
        factory.newConnection().use { connection ->
            connection.createChannel().use { channel ->
                publish(channel, command)
                publish(channel, command)
                publish(channel, command.copy(eventId = UUID.randomUUID()))
            }
        }
        repeat(3) { rabbitMq.consumeNext() }

        assertEquals(1, scalar("SELECT COUNT(*) FROM economy_progression.encounter_settlements WHERE encounter_id = '${command.encounterId}'"))
        assertEquals(2, scalar("SELECT COUNT(*) FROM economy_progression.settlement_processed_events p JOIN economy_progression.encounter_settlements s ON s.id = p.settlement_id WHERE s.encounter_id = '${command.encounterId}'"))
        assertEquals(0, scalar("SELECT balance_coins FROM economy_progression.wallets WHERE player_id = '${command.playerId}'"))

        val now = Instant.now()
        val settlement = settlementRepository.claimNext(now, now.plusSeconds(60))!!
        val applied = settlementRepository.recordCollectionApplied(
            settlementId = settlement.id,
            consequence = CollectionConsequenceResult(
                operationId = UUID.randomUUID(),
                acquisitionOutcome = AcquisitionOutcome.ACQUIRED,
                rawPayloadJson = """{"operationId":"${UUID.randomUUID()}","encounterId":"${command.encounterId}","playerId":"${command.playerId}","outcome":"VICTORY","acquisitionOutcome":"ACQUIRED"}""",
            ),
            baseRewardCoins = 125,
            duplicateBonusCoins = 0,
            now = now,
        )
        settlementRepository.complete(applied, now)

        assertEquals(SettlementRelayOutcome.PUBLISHED, relayOutbox.relayNextOne(20))
        assertNull(relayOutbox.relayNextOne(20))
        factory.newConnection().use { connection ->
            connection.createChannel().use { channel ->
                val delivery = channel.basicGet(RabbitMqSettlementAdapter.HISTORY_QUEUE, true)
                assertNotNull(delivery)
                val root = objectMapper.readTree(String(delivery!!.body, StandardCharsets.UTF_8))
                assertEquals("encounter.settlement.completed.v1", root.get("eventType").asText())
                assertEquals(command.encounterId.toString(), root.get("payload").get("encounterId").asText())
                assertEquals(125L, root.get("payload").get("reward").get("totalCoins").asLong())
                assertNotNull(UUID.fromString(root.get("payload").get("reward").get("walletTransactionId").asText()))
                assertNull(channel.basicGet(RabbitMqSettlementAdapter.ECONOMY_QUEUE, true))
            }
        }
        assertEquals(125, scalar("SELECT balance_coins FROM economy_progression.wallets WHERE player_id = '${command.playerId}'"))
        assertEquals(1, scalar("SELECT COUNT(*) FROM economy_progression.wallet_transactions WHERE operation_reference = '${settlement.id}'"))
    }

    @Test
    fun `different payload for an existing encounter is rejected to the DLQ without changing settlement`() {
        rabbitMq.consumeNext()
        val factory = connectionFactory()
        val command = SettlementTestFixtures.command()
        factory.newConnection().use { connection ->
            connection.createChannel().use { channel ->
                publish(channel, command)
                publish(channel, command.copy(eventId = UUID.randomUUID(), totalTurns = 99))
            }
        }
        rabbitMq.consumeNext()
        rabbitMq.consumeNext()

        assertEquals(1, scalar("SELECT COUNT(*) FROM economy_progression.encounter_settlements WHERE encounter_id = '${command.encounterId}'"))
        assertEquals(1, scalar("SELECT COUNT(*) FROM economy_progression.settlement_processed_events p JOIN economy_progression.encounter_settlements s ON s.id = p.settlement_id WHERE s.encounter_id = '${command.encounterId}'"))
        factory.newConnection().use { connection ->
            connection.createChannel().use { channel ->
                assertNotNull(channel.basicGet(RabbitMqSettlementAdapter.ECONOMY_DLQ, true))
            }
        }
    }

    private fun publish(channel: com.rabbitmq.client.Channel, command: EncounterCompletedCommand) {
        channel.exchangeDeclare(EconomyRabbitMqTestResource.EXCHANGE_NAME, BuiltinExchangeType.TOPIC, true)
        channel.confirmSelect()
        val envelope = objectMapper.createObjectNode().apply {
            put("eventId", command.eventId.toString())
            put("eventType", "encounter.completed.v1")
            put("eventVersion", 1)
            put("occurredAt", command.completedAt.toString())
            put("aggregateId", command.encounterId.toString())
            put("correlationId", command.correlationId)
            put("causationId", command.causationId)
            set<com.fasterxml.jackson.databind.node.ObjectNode>(
                "payload",
                objectMapper.readTree(contractMapper.encodeCommand(command)),
            )
        }
        channel.basicPublish(
            EconomyRabbitMqTestResource.EXCHANGE_NAME,
            "encounter.completed.v1",
            null,
            objectMapper.writeValueAsString(envelope).toByteArray(StandardCharsets.UTF_8),
        )
        channel.waitForConfirmsOrDie(5_000)
    }

    private fun connectionFactory() = ConnectionFactory().apply {
        host = System.getProperty(EconomyRabbitMqTestResource.HOST_PROP)
        port = System.getProperty(EconomyRabbitMqTestResource.PORT_PROP).toInt()
        username = System.getProperty(EconomyRabbitMqTestResource.USER_PROP)
        password = System.getProperty(EconomyRabbitMqTestResource.PASS_PROP)
    }

    private fun scalar(sql: String): Long = (entityManager.createNativeQuery(sql).singleResult as Number).toLong()
}
