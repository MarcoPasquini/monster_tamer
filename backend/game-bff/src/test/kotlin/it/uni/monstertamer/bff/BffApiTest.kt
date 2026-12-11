package it.uni.monstertamer.bff

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import org.hamcrest.CoreMatchers.equalTo
import org.junit.jupiter.api.Test
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Instant
import java.util.Base64
import java.util.UUID

@QuarkusTest
@TestProfile(BffTestProfile::class)
class BffApiTest {
    @Test
    fun `public api fallback returns problem details without authentication`() {
        given()
            .header("X-Correlation-ID", "bff-test-correlation")
            .`when`().get("/api/v1/not-a-service")
            .then()
            .statusCode(404)
            .contentType("application/problem+json")
            .body("code", equalTo("RESOURCE_NOT_FOUND"))
            .body("correlationId", equalTo("bff-test-correlation"))
            .header("X-Correlation-ID", "bff-test-correlation")
    }

    @Test
    fun `game routes reject missing and malformed tokens`() {
        given().`when`().get("/api/v1/game/bootstrap").then().statusCode(401)
        given().header("Authorization", "Bearer not-a-jwt")
            .`when`().get("/api/v1/game/bootstrap").then().statusCode(401)
    }

    @Test
    fun `valid token reaches the honest game not found response`() {
        given()
            .header("Authorization", "Bearer ${token()}")
            .header("X-Correlation-ID", "valid-game-token")
            .`when`().get("/api/v1/game/bootstrap")
            .then()
            .statusCode(404)
            .contentType("application/problem+json")
            .body("code", equalTo("RESOURCE_NOT_FOUND"))
            .body("correlationId", equalTo("valid-game-token"))
    }

    @Test
    fun `expired wrong issuer wrong audience and tampered tokens are rejected`() {
        val tokens = listOf(
            token(expiresAt = Instant.now().minusSeconds(60)),
            token(issuer = "https://attacker.test"),
            token(audience = "another-api"),
            tamper(token()),
        )
        tokens.forEach {
            given().header("Authorization", "Bearer $it")
                .`when`().get("/api/v1/game/bootstrap").then().statusCode(401)
        }
    }

    @Test
    fun `game read scope is mandatory`() {
        given().header("Authorization", "Bearer ${token(scope = "game:write")}")
            .`when`().get("/api/v1/game/bootstrap")
            .then()
            .statusCode(403)
            .body("code", equalTo("INSUFFICIENT_SCOPE"))
    }

    @Test
    fun `openapi is exposed`() {
        given().`when`().get("/q/openapi").then().statusCode(200)
    }

    private fun token(
        issuer: String = "https://keycloak.test/realms/monster-tamer",
        audience: String = "monster-tamer-api",
        expiresAt: Instant = Instant.now().plusSeconds(300),
        scope: String = "game:read game:write",
    ): String {
        val now = Instant.now()
        val header = base64("""{"alg":"RS256","typ":"at+jwt","kid":"test-key"}""")
        val payload = base64(
            """{"iss":"$issuer","sub":"${UUID.randomUUID()}","aud":["$audience"],"client_id":"monster-tamer-web","scope":"$scope","iat":${now.epochSecond},"nbf":${now.epochSecond},"exp":${expiresAt.epochSecond},"jti":"${UUID.randomUUID()}"}""",
        )
        val input = "$header.$payload"
        val signature = Signature.getInstance("SHA256withRSA").apply {
            initSign(testPrivateKey())
            update(input.toByteArray(Charsets.US_ASCII))
        }.sign()
        return "$input.${Base64.getUrlEncoder().withoutPadding().encodeToString(signature)}"
    }

    private fun tamper(token: String): String {
        val parts = token.split('.')
        return "${base64("""{"alg":"RS256","typ":"JWT"}""")}.${parts[1]}.${parts[2]}"
    }

    private fun testPrivateKey(): PrivateKey {
        val encoded = System.getProperty("bff.test.private-key")
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("\\s".toRegex(), "")
        return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(encoded)))
    }

    private fun base64(value: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(Charsets.UTF_8))
}
