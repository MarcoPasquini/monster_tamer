package it.uni.monstertamer.history

import com.rabbitmq.client.AMQP
import com.rabbitmq.client.BuiltinExchangeType
import com.rabbitmq.client.ConnectionFactory
import io.quarkus.test.junit.QuarkusIntegrationTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.nio.charset.StandardCharsets
import java.time.Instant
import java.util.UUID

@QuarkusIntegrationTest
@TestProfile(EncounterHistoryMessagingTestProfile::class)
class EncounterHistoryPackagedIT {
    @Test
    fun `packaged encounter-history JAR boots against PostgreSQL and RabbitMQ consumes events and enforces ownership`() {
        awaitReady()

        given().`when`().get("/api/v1/history/encounters").then().statusCode(401)

        val playerA = UUID.randomUUID()
        val playerB = UUID.randomUUID()
        val tokenA = TestJwtTokens.signedToken(playerId = playerA, scope = "game:read")
        val tokenB = TestJwtTokens.signedToken(playerId = playerB, scope = "game:read")
        val writeOnly = TestJwtTokens.signedToken(playerId = playerA, scope = "game:write")

        given()
            .header("Authorization", "Bearer $writeOnly")
            .`when`().get("/api/v1/history/encounters")
            .then()
            .statusCode(403)
            .body("code", equalTo("INSUFFICIENT_SCOPE"))

        val victoryCmd = TestHistoryFixtures.victoryAcquiredCommand(
            playerId = playerA,
            completedAt = Instant.parse("2026-12-11T10:00:00Z"),
        )
        val flightCmd = TestHistoryFixtures.flightCommand(
            playerId = playerA,
            completedAt = Instant.parse("2026-12-11T11:00:00Z"),
        )

        publishEvent(TestHistoryFixtures.toSettlementEventJson(victoryCmd))
        publishEvent(TestHistoryFixtures.toSettlementEventJson(flightCmd))

        // Wait until the packaged app consumes both RabbitMQ events into PostgreSQL
        val deadline = System.currentTimeMillis() + 15_000L
        var count = 0
        while (count < 2 && System.currentTimeMillis() < deadline) {
            count = given()
                .header("Authorization", "Bearer $tokenA")
                .`when`().get("/api/v1/history/encounters")
                .then()
                .statusCode(200)
                .extract().jsonPath().getInt("totalCount")
            if (count < 2) {
                Thread.sleep(100L)
            }
        }
        assertTrue(count == 2, "Expected packaged service to consume 2 settlement events, got $count")

        // Reverse chronological list
        given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/history/encounters")
            .then()
            .statusCode(200)
            .body("entries", hasSize<Any>(2))
            .body("entries[0].encounterId", equalTo(flightCmd.encounterId.toString()))
            .body("entries[1].encounterId", equalTo(victoryCmd.encounterId.toString()))

        // Owner detail succeeds
        given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/history/encounters/${victoryCmd.encounterId}")
            .then()
            .statusCode(200)
            .body("rewards.totalCoins", equalTo(120))
            .body("consequences.acquisitionOutcome", equalTo("ACQUIRED"))

        // Another player gets 403 OWNERSHIP_VIOLATION
        given()
            .header("Authorization", "Bearer $tokenB")
            .`when`().get("/api/v1/history/encounters/${victoryCmd.encounterId}")
            .then()
            .statusCode(403)
            .body("code", equalTo("OWNERSHIP_VIOLATION"))

        // Missing entry returns 404 HISTORY_ENTRY_NOT_FOUND
        given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/history/encounters/${UUID.randomUUID()}")
            .then()
            .statusCode(404)
            .body("code", equalTo("HISTORY_ENTRY_NOT_FOUND"))

        // OpenAPI is exposed
        given()
            .`when`().get("/q/openapi")
            .then()
            .statusCode(200)
            .body(containsString("/api/v1/history/encounters"))
    }

    private fun awaitReady() {
        val deadline = System.currentTimeMillis() + 20_000L
        var statusCode = 0
        while (statusCode != 200 && System.currentTimeMillis() < deadline) {
            statusCode = given().`when`().get("/q/health/ready").statusCode
            if (statusCode != 200) {
                Thread.sleep(100L)
            }
        }
        assertTrue(statusCode == 200, "Packaged encounter-history JAR did not become ready (last status=$statusCode)")
    }

    private fun publishEvent(body: String) {
        val factory = ConnectionFactory().apply {
            host = System.getProperty(RabbitMqBrokerTestResource.HOST_PROP)
            port = System.getProperty(RabbitMqBrokerTestResource.PORT_PROP).toInt()
            username = System.getProperty(RabbitMqBrokerTestResource.USER_PROP)
            password = System.getProperty(RabbitMqBrokerTestResource.PASS_PROP)
        }
        factory.newConnection().use { conn ->
            conn.createChannel().use { ch ->
                ch.exchangeDeclare(RabbitMqBrokerTestResource.EXCHANGE_NAME, BuiltinExchangeType.TOPIC, true)
                val props = AMQP.BasicProperties.Builder()
                    .contentType("application/json")
                    .contentEncoding("UTF-8")
                    .deliveryMode(2)
                    .build()
                ch.basicPublish(
                    RabbitMqBrokerTestResource.EXCHANGE_NAME,
                    RabbitMqBrokerTestResource.ROUTING_KEY,
                    props,
                    body.toByteArray(StandardCharsets.UTF_8),
                )
            }
        }
    }
}
