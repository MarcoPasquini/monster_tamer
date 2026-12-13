package it.uni.monstertamer.serviceauth

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens
import org.hamcrest.CoreMatchers.containsString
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
        given().header("Authorization", "Bearer ${KeycloakTestTokens.tamperedToken()}")
            .`when`().get("/test/internal").then().statusCode(401)
        given().header("Authorization", "Bearer ${KeycloakTestTokens.algNoneToken()}")
            .`when`().get("/test/internal").then().statusCode(401)
    }

    @Test
    fun `internal endpoint enforces audience scope and caller`() {
        val rejectedTokens = listOf(
            KeycloakTestTokens.serviceToken(
                clientId = "economy-progression",
                audience = "other-internal",
                scope = "collection:write",
            ),
            KeycloakTestTokens.serviceToken(
                clientId = "economy-progression",
                audience = "collection-team-internal",
                scope = "collection:read",
            ),
            KeycloakTestTokens.serviceToken(
                clientId = "another-service",
                audience = "collection-team-internal",
                scope = "collection:write",
            ),
            KeycloakTestTokens.userToken(scope = "game:read game:write"),
        )
        rejectedTokens.forEach {
            given().header("Authorization", "Bearer $it")
                .`when`().get("/test/internal").then().statusCode(403)
        }

        val expired = KeycloakTestTokens.serviceToken(
            clientId = "economy-progression",
            audience = "collection-team-internal",
            scope = "collection:write",
            expiresAt = Instant.now().minusSeconds(60),
        )
        given().header("Authorization", "Bearer $expired")
            .`when`().get("/test/internal").then().statusCode(401)

        val valid = KeycloakTestTokens.serviceToken(
            clientId = "economy-progression",
            audience = "collection-team-internal",
            scope = "collection:read collection:write",
        )
        given().header("Authorization", "Bearer $valid")
            .`when`().get("/test/internal")
            .then().statusCode(200).body(equalTo("economy-progression"))
    }

    @Test
    fun `game access endpoints enforce user audience method scopes and player subject`() {
        val playerId = UUID.randomUUID()
        val readOnly = KeycloakTestTokens.userToken(
            playerId = playerId,
            username = "ash_ketchum",
            scope = "game:read",
        )
        val writeOnly = KeycloakTestTokens.userToken(playerId = playerId, scope = "game:write")
        val readWrite = KeycloakTestTokens.userToken(playerId = playerId, scope = "game:read game:write")
        val serviceToken = KeycloakTestTokens.serviceToken(
            clientId = "economy-progression",
            audience = "collection-team-internal",
            scope = "collection:write",
        )
        val nonUuidSubject = KeycloakTestTokens.userToken(subject = "not-a-uuid", scope = "game:read")

        // GET requires game:read and extracts playerId and preferred_username
        given().header("Authorization", "Bearer $readOnly")
            .`when`().get("/test/game")
            .then().statusCode(200).body(equalTo("$playerId|ash_ketchum"))

        // GET rejects write-only token with InsufficientScopeException
        given().header("Authorization", "Bearer $writeOnly")
            .`when`().get("/test/game")
            .then().statusCode(403)
            .header("WWW-Authenticate", containsString("scope=\"game:read\""))
            .body(equalTo("INSUFFICIENT_SCOPE:game:read"))

        // POST requires game:write
        given().header("Authorization", "Bearer $readOnly")
            .`when`().post("/test/game")
            .then().statusCode(403)
            .header("WWW-Authenticate", containsString("scope=\"game:write\""))
            .body(equalTo("INSUFFICIENT_SCOPE:game:write"))

        given().header("Authorization", "Bearer $writeOnly")
            .`when`().post("/test/game")
            .then().statusCode(200).body(equalTo(playerId.toString()))

        // Explicit multi-scope annotation requires all listed scopes in order
        given().header("Authorization", "Bearer $readOnly")
            .`when`().post("/test/game/both-scopes")
            .then().statusCode(403).body(equalTo("INSUFFICIENT_SCOPE:game:write"))

        given().header("Authorization", "Bearer $writeOnly")
            .`when`().post("/test/game/both-scopes")
            .then().statusCode(403).body(equalTo("INSUFFICIENT_SCOPE:game:read"))

        given().header("Authorization", "Bearer $readWrite")
            .`when`().post("/test/game/both-scopes")
            .then().statusCode(200).body(equalTo(playerId.toString()))

        // Internal service token cannot call public player routes
        given().header("Authorization", "Bearer $serviceToken")
            .`when`().get("/test/game")
            .then().statusCode(403)

        // Non-UUID subject fails with 401
        given().header("Authorization", "Bearer $nonUuidSubject")
            .`when`().get("/test/game")
            .then().statusCode(401)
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
        val playerId = UUID.randomUUID()
        val token = KeycloakTestTokens.userToken(
            playerId = playerId,
            scope = "game:read",
        )
        given().header("Authorization", "Bearer $token")
            .`when`().get("/test/outbound/user")
            .then().statusCode(200).body(equalTo(token))
    }
}
