package it.uni.monstertamer.encounter

import com.fasterxml.jackson.databind.ObjectMapper
import com.rabbitmq.client.BuiltinExchangeType
import com.rabbitmq.client.ConnectionFactory
import io.quarkus.test.common.QuarkusTestResourceLifecycleManager
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.QuarkusTestProfile
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import it.uni.monstertamer.encounter.application.port.outbound.OutboxRepository
import it.uni.monstertamer.encounter.application.usecase.RelayOutboxEventsUseCase
import jakarta.inject.Inject
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Test
import org.testcontainers.rabbitmq.RabbitMQContainer
import java.nio.charset.StandardCharsets
import java.util.UUID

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
            "encounter.rabbitmq.host" to rabbit.host,
            "encounter.rabbitmq.port" to rabbit.amqpPort.toString(),
            "encounter.rabbitmq.tls-enabled" to "false",
            "encounter.rabbitmq.username" to rabbit.adminUsername,
            "encounter.rabbitmq.password" to rabbit.adminPassword,
            "encounter.rabbitmq.exchange" to EXCHANGE_NAME,
        )
    }

    override fun stop() {
        container?.stop()
        container = null
    }

    companion object {
        const val HOST_PROP = "encounter.test.rabbitmq.host"
        const val PORT_PROP = "encounter.test.rabbitmq.port"
        const val USER_PROP = "encounter.test.rabbitmq.user"
        const val PASS_PROP = "encounter.test.rabbitmq.pass"
        const val EXCHANGE_NAME = "monster-tamer.events"
    }
}

class EncounterMessagingTestProfile : EncounterTestProfile() {
    override fun getConfigOverrides(): Map<String, String> =
        super.getConfigOverrides() - "encounter.rabbitmq.password"

    override fun testResources(): List<QuarkusTestProfile.TestResourceEntry> =
        super.testResources() + QuarkusTestProfile.TestResourceEntry(RabbitMqBrokerTestResource::class.java)
}

@QuarkusTest
@TestProfile(EncounterMessagingTestProfile::class)
class EncounterMessagingTest {
    @Inject
    lateinit var relayOutboxEventsUseCase: RelayOutboxEventsUseCase

    @Inject
    lateinit var outboxRepository: OutboxRepository

    @Inject
    lateinit var objectMapper: ObjectMapper

    @Test
    fun `completing an encounter persists outbox record and relays EncounterCompletedV1 to RabbitMQ`() {
        val factory = createConnectionFactory()
        val queueName = "economy.encounter-settlement.v1.test-${UUID.randomUUID()}"

        factory.newConnection().use { conn ->
            conn.createChannel().use { ch ->
                ch.exchangeDeclare(RabbitMqBrokerTestResource.EXCHANGE_NAME, BuiltinExchangeType.TOPIC, true)
                ch.queueDeclare(queueName, true, false, false, null)
                ch.queueBind(queueName, RabbitMqBrokerTestResource.EXCHANGE_NAME, "encounter.completed.v1")
            }
        }

        try {
            val playerId = UUID.randomUUID()
            val token = TestJwtTokens.signedToken(playerId)
            val correlationId = "corr-msg-${UUID.randomUUID()}"

            val optionId = given()
                .header("Authorization", "Bearer $token")
                .header("X-Correlation-ID", correlationId)
                .`when`().post("/api/v1/encounters/options")
                .then().statusCode(200)
                .extract().path<String>("optionGenerationId")

            val encounterId = given()
                .header("Authorization", "Bearer $token")
                .header("Idempotency-Key", "msg-start-1")
                .header("X-Correlation-ID", correlationId)
                .contentType("application/json")
                .body("""{"optionGenerationId":"$optionId"}""")
                .`when`().post("/api/v1/encounters")
                .then().statusCode(201)
                .extract().path<String>("encounterId")

            // Finish encounter via ATTACK until VICTORY
            val cmdId = UUID.randomUUID()
            given()
                .header("Authorization", "Bearer $token")
                .header("X-Correlation-ID", correlationId)
                .contentType("application/json")
                .body(
                    """
                    {
                      "commandId":"$cmdId",
                      "expectedVersion":1,
                      "type":"ATTACK",
                      "abilityId":"${StubUpstreamServicesResource.AQUA_JET_ID}"
                    }
                    """.trimIndent(),
                )
                .`when`().post("/api/v1/encounters/$encounterId/actions")
                .then().statusCode(200)

            var status = given()
                .header("Authorization", "Bearer $token")
                .`when`().get("/api/v1/encounters/$encounterId")
                .then().statusCode(200)
                .extract().path<String>("status")
            var version = 2L
            while (status == "ACTIVE") {
                status = given()
                    .header("Authorization", "Bearer $token")
                    .header("X-Correlation-ID", correlationId)
                    .contentType("application/json")
                    .body(
                        """
                        {
                          "commandId":"${UUID.randomUUID()}",
                          "expectedVersion":$version,
                          "type":"ATTACK",
                          "abilityId":"${StubUpstreamServicesResource.AQUA_JET_ID}"
                        }
                        """.trimIndent(),
                    )
                    .`when`().post("/api/v1/encounters/$encounterId/actions")
                    .then().statusCode(200)
                    .extract().path("encounter.status")
                version++
            }
            assertEquals("VICTORY", status)

            val relayResult = relayOutboxEventsUseCase.relayPendingBatch()
            assertEquals(1, relayResult.published)
            assertEquals(0L, outboxRepository.countPending())

            // Second relay run is a no-op (published events are never claimed again)
            val secondRelay = relayOutboxEventsUseCase.relayPendingBatch()
            assertEquals(0, secondRelay.claimed)

            factory.newConnection().use { conn ->
                conn.createChannel().use { ch ->
                    val delivery = ch.basicGet(queueName, true)
                    assertNotNull(delivery, "Expected EncounterCompletedV1 message in RabbitMQ queue")
                    val bodyJson = String(delivery!!.body, StandardCharsets.UTF_8)
                    val root = objectMapper.readTree(bodyJson)
                    assertEquals("encounter.completed.v1", root.get("eventType").asText())
                    assertEquals(1, root.get("eventVersion").asInt())
                    assertEquals(encounterId, root.get("aggregateId").asText())
                    assertEquals(correlationId, root.get("correlationId").asText())
                    val payload = root.get("payload")
                    assertEquals(encounterId, payload.get("encounterId").asText())
                    assertEquals(playerId.toString(), payload.get("playerId").asText())
                    assertEquals("VICTORY", payload.get("outcome").asText())
                    assertNotNull(payload.get("defeatedOpponent").get("speciesId"))
                    assertEquals(2, payload.get("teamMonsters").size())
                    assertNotNull(payload.get("knockedOutOrder"))
                    assertEquals(0, payload.get("knockedOutOrder").size())
                }
            }
        } finally {
            deleteQueueQuietly(factory, queueName)
        }
    }

    @Test
    fun `publishing without a matching binding leaves outbox event pending and delivers once bound`() {
        val factory = createConnectionFactory()
        val playerId = UUID.randomUUID()
        val token = TestJwtTokens.signedToken(playerId)
        val correlationId = "corr-unrouted-${UUID.randomUUID()}"

        val optionId = given()
            .header("Authorization", "Bearer $token")
            .header("X-Correlation-ID", correlationId)
            .`when`().post("/api/v1/encounters/options")
            .then().statusCode(200)
            .extract().path<String>("optionGenerationId")

        val encounterId = given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", "msg-start-unrouted")
            .header("X-Correlation-ID", correlationId)
            .contentType("application/json")
            .body("""{"optionGenerationId":"$optionId"}""")
            .`when`().post("/api/v1/encounters")
            .then().statusCode(201)
            .extract().path<String>("encounterId")

        given()
            .header("Authorization", "Bearer $token")
            .header("X-Correlation-ID", correlationId)
            .contentType("application/json")
            .body("""{"commandId":"${UUID.randomUUID()}","expectedVersion":1,"type":"FLIGHT"}""")
            .`when`().post("/api/v1/encounters/$encounterId/actions")
            .then().statusCode(200)

        assertEquals(1L, outboxRepository.countPending())

        // Publish while no queue is bound to monster-tamer.events -> must NOT be marked PUBLISHED
        val unroutedRelay = relayOutboxEventsUseCase.relayPendingBatch()
        assertEquals(1, unroutedRelay.claimed)
        assertEquals(0, unroutedRelay.published)
        assertEquals(1, unroutedRelay.failed)
        assertEquals(0, unroutedRelay.permanentlyFailed)
        assertEquals(1L, outboxRepository.countPending())

        // Once a durable consumer queue is bound, retry delivers the pending outbox record
        val queueName = "economy.encounter-settlement.v1.unrouted-${UUID.randomUUID()}"
        factory.newConnection().use { conn ->
            conn.createChannel().use { ch ->
                ch.exchangeDeclare(RabbitMqBrokerTestResource.EXCHANGE_NAME, BuiltinExchangeType.TOPIC, true)
                ch.queueDeclare(queueName, true, false, false, null)
                ch.queueBind(queueName, RabbitMqBrokerTestResource.EXCHANGE_NAME, "encounter.completed.v1")
            }
        }

        try {
            var delivered = false
            val deadline = System.currentTimeMillis() + 10_000L
            while (!delivered && System.currentTimeMillis() < deadline) {
                val retry = relayOutboxEventsUseCase.relayPendingBatch()
                if (retry.published == 1) {
                    delivered = true
                } else {
                    Thread.sleep(250L)
                }
            }
            assertEquals(true, delivered, "Expected pending outbox event to be delivered after binding")
            assertEquals(0L, outboxRepository.countPending())

            factory.newConnection().use { conn ->
                conn.createChannel().use { ch ->
                    val delivery = ch.basicGet(queueName, true)
                    assertNotNull(delivery, "Expected EncounterCompletedV1 message after binding")
                    val root = objectMapper.readTree(String(delivery!!.body, StandardCharsets.UTF_8))
                    val payload = root.get("payload")
                    assertEquals(encounterId, root.get("aggregateId").asText())
                    assertEquals("FLIGHT", payload.get("outcome").asText())
                    assertNotNull(payload.get("knockedOutOrder"))
                    val penalizedId = payload.get("flightPenaltyMonsterId")?.takeIf { !it.isNull }?.asText()
                    if (penalizedId != null) {
                        val penalizedTeam = payload.get("teamMonsters").first { it.get("ownedMonsterId").asText() == penalizedId }
                        val penalizedSnapshot = payload.get("teamSnapshot").first { it.get("ownedMonsterId").asText() == penalizedId }
                        assertEquals(0, penalizedTeam.get("remainingHp").asInt())
                        assertEquals(0, penalizedSnapshot.get("remainingHp").asInt())
                    }
                }
            }
        } finally {
            deleteQueueQuietly(factory, queueName)
        }
    }

    private fun createConnectionFactory(): ConnectionFactory = ConnectionFactory().apply {
        host = System.getProperty(RabbitMqBrokerTestResource.HOST_PROP)
        port = System.getProperty(RabbitMqBrokerTestResource.PORT_PROP).toInt()
        username = System.getProperty(RabbitMqBrokerTestResource.USER_PROP)
        password = System.getProperty(RabbitMqBrokerTestResource.PASS_PROP)
    }

    private fun deleteQueueQuietly(factory: ConnectionFactory, queueName: String) {
        factory.newConnection().use { conn ->
            conn.createChannel().use { ch ->
                ch.queueDelete(queueName)
            }
        }
    }
}
