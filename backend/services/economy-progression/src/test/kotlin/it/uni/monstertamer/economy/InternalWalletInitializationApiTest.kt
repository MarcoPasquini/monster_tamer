package it.uni.monstertamer.economy

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens
import jakarta.inject.Inject
import jakarta.persistence.EntityManager
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.Matchers.notNullValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.util.UUID

@QuarkusTest
@TestProfile(EconomyTestProfile::class)
class InternalWalletInitializationApiTest {
    @Inject
    lateinit var entityManager: EntityManager

    @Test
    fun `initializes a persisted wallet row and replays idempotently`() {
        val playerId = UUID.randomUUID()
        val idempotencyKey = UUID.randomUUID().toString()
        val serviceToken = serviceToken()

        val initialCount = countWalletRows(playerId)
        assertEquals(0L, initialCount)

        val firstOperationId = given()
            .header("Authorization", "Bearer $serviceToken")
            .header("Idempotency-Key", idempotencyKey)
            .contentType(ContentType.JSON)
            .body(mapOf("playerId" to playerId.toString()))
            .`when`().post("/internal/v1/economy/wallets/initialize")
            .then()
            .statusCode(201)
            .header("Cache-Control", equalTo("no-store"))
            .body("operationId", notNullValue())
            .body("playerId", equalTo(playerId.toString()))
            .body("balanceCoins", equalTo(0))
            .extract().path<String>("operationId")

        assertEquals(1L, countWalletRows(playerId))
        assertEquals(0L, queryWalletBalance(playerId))

        // Replay with identical key and payload returns exact persisted operation
        given()
            .header("Authorization", "Bearer $serviceToken")
            .header("Idempotency-Key", idempotencyKey)
            .contentType(ContentType.JSON)
            .body(mapOf("playerId" to playerId.toString()))
            .`when`().post("/internal/v1/economy/wallets/initialize")
            .then()
            .statusCode(201)
            .body("operationId", equalTo(firstOperationId))
            .body("playerId", equalTo(playerId.toString()))
            .body("balanceCoins", equalTo(0))

        assertEquals(1L, countWalletRows(playerId))

        // Reusing same key for a different player fails with 409 IDEMPOTENCY_KEY_REUSED
        given()
            .header("Authorization", "Bearer $serviceToken")
            .header("Idempotency-Key", idempotencyKey)
            .contentType(ContentType.JSON)
            .body(mapOf("playerId" to UUID.randomUUID().toString()))
            .`when`().post("/internal/v1/economy/wallets/initialize")
            .then()
            .statusCode(409)
            .contentType("application/problem+json")
            .body("code", equalTo("IDEMPOTENCY_KEY_REUSED"))
    }

    @Test
    fun `preserves existing non-zero wallet balance if player already had a wallet`() {
        val playerId = UUID.randomUUID()
        val userToken = userToken(playerId)

        given()
            .header("Authorization", "Bearer $userToken")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .`when`().post("/api/v1/economy/daily-bonus/claim")
            .then()
            .statusCode(200)
            .body("walletBalanceCoins", equalTo(100))

        given()
            .header("Authorization", "Bearer ${serviceToken()}")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(ContentType.JSON)
            .body(mapOf("playerId" to playerId.toString()))
            .`when`().post("/internal/v1/economy/wallets/initialize")
            .then()
            .statusCode(201)
            .body("playerId", equalTo(playerId.toString()))
            .body("balanceCoins", equalTo(100))

        assertEquals(100L, queryWalletBalance(playerId))
    }

    @Test
    fun `enforces service client authentication, audience isolation, scope, and validation`() {
        val playerId = UUID.randomUUID()
        val body = mapOf("playerId" to playerId.toString())

        // Missing auth -> 401
        given()
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(ContentType.JSON)
            .body(body)
            .`when`().post("/internal/v1/economy/wallets/initialize")
            .then()
            .statusCode(401)

        // Player JWT -> 403
        given()
            .header("Authorization", "Bearer ${userToken(playerId)}")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(ContentType.JSON)
            .body(body)
            .`when`().post("/internal/v1/economy/wallets/initialize")
            .then()
            .statusCode(403)
            .contentType("application/problem+json")
            .body("code", equalTo("FORBIDDEN"))

        // Wrong service client -> 403
        given()
            .header("Authorization", "Bearer ${serviceToken(clientId = "encounter")}")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(ContentType.JSON)
            .body(body)
            .`when`().post("/internal/v1/economy/wallets/initialize")
            .then()
            .statusCode(403)
            .contentType("application/problem+json")
            .body("code", equalTo("FORBIDDEN"))

        // Wrong scope -> 403
        given()
            .header("Authorization", "Bearer ${serviceToken(scope = "economy:read")}")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(ContentType.JSON)
            .body(body)
            .`when`().post("/internal/v1/economy/wallets/initialize")
            .then()
            .statusCode(403)
            .contentType("application/problem+json")
            .body("code", equalTo("FORBIDDEN"))

        // Internal service token cannot call public /api/v1/economy endpoints -> 403
        given()
            .header("Authorization", "Bearer ${serviceToken(scope = "game:read game:write economy:write")}")
            .`when`().get("/api/v1/economy/wallet")
            .then()
            .statusCode(403)
            .contentType("application/problem+json")
            .body("code", equalTo("FORBIDDEN"))

        // Missing Idempotency-Key -> 400
        given()
            .header("Authorization", "Bearer ${serviceToken()}")
            .contentType(ContentType.JSON)
            .body(body)
            .`when`().post("/internal/v1/economy/wallets/initialize")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .body("code", equalTo("INVALID_IDEMPOTENCY_KEY"))

        // Invalid playerId -> 400
        given()
            .header("Authorization", "Bearer ${serviceToken()}")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(ContentType.JSON)
            .body(mapOf("playerId" to "not-a-uuid"))
            .`when`().post("/internal/v1/economy/wallets/initialize")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("INVALID_WALLET_INITIALIZATION"))

        // Unknown field -> 400 MALFORMED_REQUEST
        given()
            .header("Authorization", "Bearer ${serviceToken()}")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","balanceCoins":999999}""")
            .`when`().post("/internal/v1/economy/wallets/initialize")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("MALFORMED_REQUEST"))
    }

    private fun countWalletRows(playerId: UUID): Long =
        (
            entityManager.createNativeQuery(
                "SELECT count(*) FROM economy_progression.wallets WHERE player_id = :playerId",
            )
                .setParameter("playerId", playerId)
                .singleResult as Number
            ).toLong()

    private fun queryWalletBalance(playerId: UUID): Long =
        (
            entityManager.createNativeQuery(
                "SELECT balance_coins FROM economy_progression.wallets WHERE player_id = :playerId",
            )
                .setParameter("playerId", playerId)
                .singleResult as Number
            ).toLong()

    private fun serviceToken(
        clientId: String = "player-profile",
        audience: String = "economy-progression-internal",
        scope: String = "economy:write",
    ): String = KeycloakTestTokens.serviceToken(
        clientId = clientId,
        audience = audience,
        scope = scope,
    )

    private fun userToken(playerId: UUID): String = KeycloakTestTokens.userToken(
        playerId = playerId,
        scope = "game:read game:write",
    )
}
