package it.uni.monstertamer.profile

import io.quarkus.test.junit.QuarkusIntegrationTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.Test
import java.util.UUID

@QuarkusIntegrationTest
@TestProfile(PlayerProfileTestProfile::class)
class PlayerProfilePackagedIT {
    @Test
    fun `packaged player-profile JAR boots against PostgreSQL and enforces auth initialization ownership and friends`() {
        given().`when`().get("/q/health/ready").then().statusCode(200)
        given().`when`().get("/api/v1/players/me").then().statusCode(401)
        given().`when`().get("/api/v1/friends").then().statusCode(401)

        val playerA = UUID.randomUUID()
        val playerB = UUID.randomUUID()
        val tokenA = TestJwtTokens.sign(subject = playerA.toString())
        val tokenB = TestJwtTokens.sign(subject = playerB.toString())
        val readOnlyA = TestJwtTokens.sign(subject = playerA.toString(), scope = "game:read")

        // Scope check
        given()
            .header("Authorization", "Bearer $readOnlyA")
            .contentType(ContentType.JSON)
            .body("""{"displayName":"Denied"}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(403)
            .body("code", equalTo("INSUFFICIENT_SCOPE"))

        // Profile reads derive playerId strictly from JWT sub
        given()
            .header("Authorization", "Bearer $tokenA")
            .queryParam("playerId", playerB.toString())
            .`when`().get("/api/v1/players/me")
            .then()
            .statusCode(200)
            .body("playerId", equalTo(playerA.toString()))

        // Seeded avatars & factions
        val avatarId = given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/players/avatars")
            .then()
            .statusCode(200)
            .body("avatars", hasSize<Any>(6))
            .extract().jsonPath().getString("avatars[0].id")

        val factionId = given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/players/factions")
            .then()
            .statusCode(200)
            .body("factions", hasSize<Any>(4))
            .extract().jsonPath().getString("factions[0].id")

        // Customize profiles
        given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body("""{"displayName":"PackagedA","avatarId":"$avatarId","factionId":"$factionId"}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(200)
            .body("displayName", equalTo("PackagedA"))
            .body("version", equalTo(1))

        given()
            .header("Authorization", "Bearer $tokenB")
            .contentType(ContentType.JSON)
            .body("""{"displayName":"PackagedB"}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(200)

        // End-to-end game initialization (OIDC client_credentials -> Collection + @AccessToken -> Economy)
        val initKey = "packaged-init-${UUID.randomUUID()}"
        val initBody = """{"starterSpeciesIds":["${StubUpstreamServerResource.PYROKIT_SPECIES_ID}"]}"""
        val operationId = given()
            .header("Authorization", "Bearer $tokenA")
            .header("Idempotency-Key", initKey)
            .contentType(ContentType.JSON)
            .body(initBody)
            .`when`().post("/api/v1/players/me/initialization")
            .then()
            .statusCode(201)
            .body("status", equalTo("COMPLETED"))
            .body("replayed", equalTo(false))
            .body("profile.initialized", equalTo(true))
            .body("grantedStarters", hasSize<Any>(1))
            .body("walletBalanceCoins", equalTo(0))
            .extract().jsonPath().getString("operationId")

        // Idempotent replay
        given()
            .header("Authorization", "Bearer $tokenA")
            .header("Idempotency-Key", initKey)
            .contentType(ContentType.JSON)
            .body(initBody)
            .`when`().post("/api/v1/players/me/initialization")
            .then()
            .statusCode(201)
            .body("operationId", equalTo(operationId))
            .body("replayed", equalTo(true))

        // Friend request + ownership enforcement + accept + remove
        val friendshipId = given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"$playerB"}""")
            .`when`().post("/api/v1/friends/requests")
            .then()
            .statusCode(201)
            .extract().jsonPath().getString("friendshipId")

        given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().post("/api/v1/friends/requests/$friendshipId/accept")
            .then()
            .statusCode(403)
            .body("code", equalTo("OWNERSHIP_VIOLATION"))

        given()
            .header("Authorization", "Bearer $tokenB")
            .`when`().post("/api/v1/friends/requests/$friendshipId/accept")
            .then()
            .statusCode(200)
            .body("status", equalTo("ACCEPTED"))

        given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/friends")
            .then()
            .statusCode(200)
            .body("friends", hasSize<Any>(1))

        given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().delete("/api/v1/friends/$playerB")
            .then()
            .statusCode(204)

        // OpenAPI exposed
        given()
            .`when`().get("/q/openapi")
            .then()
            .statusCode(200)
            .body(containsString("/api/v1/players/me"))
            .body(containsString("/api/v1/players/me/initialization"))
            .body(containsString("/api/v1/friends"))
    }
}
