package it.uni.monstertamer.bff

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens
import org.hamcrest.CoreMatchers.equalTo
import org.junit.jupiter.api.Test
import java.time.Instant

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
            .header("Authorization", "Bearer ${KeycloakTestTokens.userToken()}")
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
            KeycloakTestTokens.userToken(expiresAt = Instant.now().minusSeconds(60)),
            KeycloakTestTokens.userToken(issuer = "https://attacker.test"),
            KeycloakTestTokens.userToken(audience = "another-api"),
            KeycloakTestTokens.tamperedToken(),
            KeycloakTestTokens.algNoneToken(),
        )
        tokens.forEach {
            given().header("Authorization", "Bearer $it")
                .`when`().get("/api/v1/game/bootstrap").then().statusCode(401)
        }
    }

    @Test
    fun `game read scope is mandatory`() {
        given().header("Authorization", "Bearer ${KeycloakTestTokens.userToken(scope = "game:write")}")
            .`when`().get("/api/v1/game/bootstrap")
            .then()
            .statusCode(403)
            .body("code", equalTo("INSUFFICIENT_SCOPE"))
    }

    @Test
    fun `unsupported HTTP methods on game and fallback routes return 405 METHOD_NOT_ALLOWED Problem Details`() {
        val token = KeycloakTestTokens.userToken()
        val methods = listOf("POST", "PUT", "DELETE")

        for (method in methods) {
            val bootstrapCorrelation = "bff-405-boot-$method"
            given()
                .header("Authorization", "Bearer $token")
                .header("X-Correlation-ID", bootstrapCorrelation)
                .request(method, "/api/v1/game/bootstrap")
                .then()
                .statusCode(405)
                .contentType("application/problem+json")
                .header("X-Correlation-ID", equalTo(bootstrapCorrelation))
                .body("status", equalTo(405))
                .body("code", equalTo("METHOD_NOT_ALLOWED"))
                .body("correlationId", equalTo(bootstrapCorrelation))

            val fallbackCorrelation = "bff-405-fb-$method"
            given()
                .header("X-Correlation-ID", fallbackCorrelation)
                .request(method, "/api/unknown")
                .then()
                .statusCode(405)
                .contentType("application/problem+json")
                .header("X-Correlation-ID", equalTo(fallbackCorrelation))
                .body("status", equalTo(405))
                .body("code", equalTo("METHOD_NOT_ALLOWED"))
                .body("correlationId", equalTo(fallbackCorrelation))
        }
    }

    @Test
    fun `openapi is exposed`() {
        given()
            .accept("application/yaml")
            .`when`().get("/q/openapi")
            .then()
            .statusCode(200)
            .body(org.hamcrest.Matchers.containsString("https://localhost:8443"))
            .body(org.hamcrest.Matchers.containsString("ProblemDetails"))
            .body(org.hamcrest.Matchers.containsString("bearerAuth"))
            .body(org.hamcrest.Matchers.containsString("/api/v1/game/{resource}"))
    }
}
