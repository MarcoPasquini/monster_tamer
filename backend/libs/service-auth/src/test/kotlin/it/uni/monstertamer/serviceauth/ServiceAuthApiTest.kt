package it.uni.monstertamer.serviceauth

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import org.hamcrest.CoreMatchers.equalTo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

@QuarkusTest
@TestProfile(ServiceAuthTestProfile::class)
class ServiceAuthApiTest {
    @Test
    fun `internal endpoint requires an authenticated service token`() {
        given().`when`().get("/test/internal").then().statusCode(401)
        given().header("Authorization", "Bearer not-a-jwt")
            .`when`().get("/test/internal").then().statusCode(401)
    }

    @Test
    fun `internal endpoint enforces audience scope and caller`() {
        val rejectedTokens = listOf(
            ServiceAuthTestTokens.token(audience = "other-internal"),
            ServiceAuthTestTokens.token(scope = "roster:read"),
            ServiceAuthTestTokens.token(clientId = "another-service"),
            ServiceAuthTestTokens.token(audience = "monster-tamer-api", scope = "game:read game:write"),
        )
        rejectedTokens.forEach {
            given().header("Authorization", "Bearer $it")
                .`when`().get("/test/internal").then().statusCode(403)
        }

        given().header(
            "Authorization",
            "Bearer ${ServiceAuthTestTokens.token(expiresAt = Instant.now().minusSeconds(60))}",
        ).`when`().get("/test/internal").then().statusCode(401)

        given().header("Authorization", "Bearer ${ServiceAuthTestTokens.token()}")
            .`when`().get("/test/internal")
            .then().statusCode(200).body(equalTo("economy-progression"))
    }

    @Test
    fun `oidc client filter obtains and caches a service token`() {
        OAuthTestResource.requests.set(0)
        repeat(2) {
            given().`when`().get("/test/outbound/service")
                .then().statusCode(200).body(equalTo("economy-progression"))
        }
        assertEquals(1, OAuthTestResource.requests.get())
    }

    @Test
    fun `access token filter propagates the current user token unchanged`() {
        val playerId = UUID.randomUUID().toString()
        val token = ServiceAuthTestTokens.token(
            subject = playerId,
            clientId = "monster-tamer-web",
            audience = "monster-tamer-api",
            scope = "game:read",
        )
        given().header("Authorization", "Bearer $token")
            .`when`().get("/test/outbound/user")
            .then().statusCode(200).body(equalTo(token))
    }
}
