package it.uni.monstertamer.economy

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.Matchers.emptyOrNullString
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Test
import java.util.UUID

@QuarkusTest
@TestProfile(EconomyTestProfile::class)
class EconomyApiTest {
    @Test
    fun `wallet starts at zero and daily bonus status previews today's and next day's reward`() {
        val playerId = UUID.randomUUID()
        val token = token(subject = playerId)

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/economy/wallet")
            .then()
            .statusCode(200)
            .body("balanceCoins", equalTo(0))

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/economy/daily-bonus")
            .then()
            .statusCode(200)
            .body("claimedToday", equalTo(false))
            .body("todayRewardCoins", equalTo(100))
            .body("nextDayRewardCoins", equalTo(125))
            .body("claimedDatesThisMonth", hasSize<Any>(0))

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/economy/wallet")
            .then()
            .statusCode(200)
            .body("balanceCoins", equalTo(0))
    }

    @Test
    fun `daily bonus credits once per game date and returns the original result for an idempotent retry`() {
        val playerId = UUID.randomUUID()
        val token = token(subject = playerId)
        val idempotencyKey = UUID.randomUUID().toString()

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", idempotencyKey)
            .`when`().post("/api/v1/economy/daily-bonus/claim")
            .then()
            .statusCode(200)
            .body("coinsGranted", equalTo(100))
            .body("walletBalanceCoins", equalTo(100))
            .body("nextDayRewardCoins", equalTo(125))

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", idempotencyKey)
            .`when`().post("/api/v1/economy/daily-bonus/claim")
            .then()
            .statusCode(200)
            .body("coinsGranted", equalTo(100))
            .body("walletBalanceCoins", equalTo(100))

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .`when`().post("/api/v1/economy/daily-bonus/claim")
            .then()
            .statusCode(200)
            .body("coinsGranted", equalTo(100))
            .body("walletBalanceCoins", equalTo(100))

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/economy/wallet")
            .then()
            .statusCode(200)
            .body("balanceCoins", equalTo(100))

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/economy/daily-bonus")
            .then()
            .statusCode(200)
            .body("claimedToday", equalTo(true))
            .body("claimedDatesThisMonth", hasSize<Any>(1))
    }

    @Test
    fun `economy endpoints require authentication and corresponding scope`() {
        given()
            .`when`().get("/api/v1/economy/wallet")
            .then()
            .statusCode(401)

        given()
            .header("Authorization", "Bearer ${token(scope = "game:write")}")
            .`when`().get("/api/v1/economy/wallet")
            .then()
            .statusCode(403)
            .body("code", equalTo("INSUFFICIENT_SCOPE"))
            .body("correlationId", not(emptyOrNullString()))

        given()
            .header("Authorization", "Bearer ${token(scope = "game:read")}")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .`when`().post("/api/v1/economy/daily-bonus/claim")
            .then()
            .statusCode(403)
            .body("code", equalTo("INSUFFICIENT_SCOPE"))
    }

    @Test
    fun `claim requires a valid idempotency key`() {
        val playerId = UUID.randomUUID()
        val token = token(subject = playerId)

        given()
            .header("Authorization", "Bearer $token")
            .`when`().post("/api/v1/economy/daily-bonus/claim")
            .then()
            .statusCode(400)
            .body("code", equalTo("INVALID_IDEMPOTENCY_KEY"))

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", "invalid key")
            .`when`().post("/api/v1/economy/daily-bonus/claim")
            .then()
            .statusCode(400)
            .body("code", equalTo("INVALID_IDEMPOTENCY_KEY"))
    }

    @Test
    fun `potion options expose the configured tiers and prices`() {
        val token = token()

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/economy/potions")
            .then()
            .statusCode(200)
            .body("size()", equalTo(3))
            .body("[0].tier", equalTo("BASE"))
            .body("[0].priceCoins", equalTo(100))
            .body("[0].healAmountHp", equalTo(25))
            .body("[1].tier", equalTo("PRO"))
            .body("[1].priceCoins", equalTo(200))
            .body("[1].healAmountHp", equalTo(50))
            .body("[2].tier", equalTo("ULTRA"))
            .body("[2].priceCoins", equalTo(375))
            .body("[2].healAmountHp", equalTo(100))
    }

    @Test
    fun `healing purchase rejects unknown potion tiers before starting a workflow`() {
        val token = token()

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType("application/json")
            .body("""{"ownedMonsterId":"${UUID.randomUUID()}","potionTier":"MEGA"}""")
            .`when`().post("/api/v1/economy/purchases/heal")
            .then()
            .statusCode(400)
            .body("code", equalTo("INVALID_POTION_TIER"))
    }

    @Test
    fun `upgrade quote requires an owned monster identifier`() {
        given()
            .header("Authorization", "Bearer ${token()}")
            .queryParam("ownedMonsterId", "not-a-uuid")
            .`when`().get("/api/v1/economy/upgrades/quote")
            .then()
            .statusCode(400)
            .body("code", equalTo("INVALID_UPGRADE_PURCHASE"))
    }

    @Test
    fun `upgrade purchase requires the quoted upgrade count and an idempotency key`() {
        val token = token()
        val monsterId = UUID.randomUUID()

        given()
            .header("Authorization", "Bearer $token")
            .contentType("application/json")
            .body("""{"ownedMonsterId":"$monsterId","expectedSuccessfulUpgradeCount":0}""")
            .`when`().post("/api/v1/economy/purchases/upgrade")
            .then()
            .statusCode(400)
            .body("code", equalTo("INVALID_IDEMPOTENCY_KEY"))

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType("application/json")
            .body("""{"ownedMonsterId":"$monsterId"}""")
            .`when`().post("/api/v1/economy/purchases/upgrade")
            .then()
            .statusCode(400)
            .body("code", equalTo("INVALID_UPGRADE_PURCHASE"))
    }

    @Test
    fun `malformed JSON, empty request body, and unknown routes return Problem Details`() {
        val token = token()

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType("application/json")
            .body("{not-valid-json")
            .`when`().post("/api/v1/economy/purchases/heal")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .body("code", equalTo("MALFORMED_REQUEST"))

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType("application/json")
            .body("")
            .`when`().post("/api/v1/economy/purchases/upgrade")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .body("code", equalTo("INVALID_UPGRADE_PURCHASE"))

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/economy/does-not-exist")
            .then()
            .statusCode(404)
            .contentType("application/problem+json")
            .body("code", equalTo("RESOURCE_NOT_FOUND"))
    }

    private fun token(
        subject: UUID = UUID.randomUUID(),
        issuer: String = KeycloakTestTokens.DEFAULT_ISSUER,
        audience: String = KeycloakTestTokens.DEFAULT_USER_AUDIENCE,
        scope: String = "game:read game:write",
    ): String = KeycloakTestTokens.userToken(
        playerId = subject,
        issuer = issuer,
        audience = audience,
        scope = scope,
    )
}
