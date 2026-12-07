package it.uni.monstertamer.economy

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.Test
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Instant
import java.util.Base64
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

    private fun token(
        subject: UUID = UUID.randomUUID(),
        issuer: String = "https://iam.test",
        audience: String = "monster-tamer-api",
        scope: String = "game:read game:write",
    ): String {
        val now = Instant.now()
        val header = base64("""{"alg":"RS256","typ":"at+jwt"}""")
        val payload = base64(
            """{"iss":"$issuer","sub":"$subject","aud":["$audience"],"client_id":"monster-tamer-web","scope":"$scope","iat":${now.epochSecond},"nbf":${now.epochSecond},"exp":${now.plusSeconds(300).epochSecond},"jti":"${UUID.randomUUID()}"}""",
        )
        val input = "$header.$payload"
        val signature = Signature.getInstance("SHA256withRSA").apply {
            initSign(testPrivateKey())
            update(input.toByteArray(Charsets.US_ASCII))
        }.sign()
        return "$input.${Base64.getUrlEncoder().withoutPadding().encodeToString(signature)}"
    }

    private fun testPrivateKey(): PrivateKey {
        val encoded = System.getProperty(EconomyTestProfile.PRIVATE_KEY_PROPERTY)
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("\\s".toRegex(), "")
        return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(encoded)))
    }

    private fun base64(value: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(Charsets.UTF_8))
}
