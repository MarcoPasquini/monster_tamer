package it.uni.monstertamer.profile

import io.quarkus.test.junit.QuarkusIntegrationTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.not
import org.hamcrest.CoreMatchers.notNullValue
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
        val suffix = UUID.randomUUID().toString().take(6)

        val tokenA = TestJwtTokens.sign(subject = playerA.toString(), preferredUsername = "pkg_a_$suffix")
        val tokenB = TestJwtTokens.sign(subject = playerB.toString(), preferredUsername = "pkg_b_$suffix")
        val readOnlyA = TestJwtTokens.sign(subject = playerA.toString(), scope = "game:read")

        given()
            .header("Authorization", "Bearer $readOnlyA")
            .contentType(ContentType.JSON)
            .body("""{"displayName":"Denied"}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(403)
            .body("code", equalTo("INSUFFICIENT_SCOPE"))

        given()
            .header("Authorization", "Bearer $tokenA")
            .queryParam("playerId", playerB.toString())
            .`when`().get("/api/v1/players/me")
            .then()
            .statusCode(200)
            .body("playerId", equalTo(playerA.toString()))
            .body("username", equalTo("pkg_a_$suffix"))

        val avatarId = given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/players/avatars")
            .then()
            .statusCode(200)
            .body("avatars", hasSize<Any>(4))
            .body("avatars[0].imageKey", equalTo("avatars/moon-traveler.png"))
            .body("avatars[0].imageUrl", containsString("/api/v1/players/assets/avatars/moon-traveler.png"))
            .extract().jsonPath().getString("avatars[0].id")

        given()
            .`when`().get("/api/v1/players/assets/avatars/moon-traveler.png")
            .then()
            .statusCode(200)
            .contentType(containsString("image/png"))
            .header("Cache-Control", equalTo("public, max-age=31536000, immutable"))

        given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/players/factions")
            .then()
            .statusCode(404)

        given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body("""{"displayName":"PackagedA","avatarId":"$avatarId"}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(200)
            .body("displayName", equalTo("PackagedA"))
            .body("version", equalTo(1))

        // End-to-end game initialization (Keycloak OIDC client_credentials -> Collection + Economy)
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
            .body("walletOperationId", notNullValue())
            .body("walletBalanceCoins", equalTo(0))
            .extract().jsonPath().getString("operationId")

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

        // Player B PATCH without initialization keeps initialized=false, so playerB is not yet searchable or invitable
        given()
            .header("Authorization", "Bearer $tokenB")
            .contentType(ContentType.JSON)
            .body("""{"timezone":"UTC"}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(200)
            .body("initialized", equalTo(false))

        given()
            .header("Authorization", "Bearer $tokenA")
            .queryParam("query", "pkg_b_$suffix")
            .`when`().get("/api/v1/players/search")
            .then()
            .statusCode(200)
            .body("totalCount", equalTo(0))
            .body("players", hasSize<Any>(0))

        given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"$playerB"}""")
            .`when`().post("/api/v1/friends/requests")
            .then()
            .statusCode(404)
            .body("code", equalTo("PLAYER_NOT_FOUND"))

        given()
            .header("Authorization", "Bearer $tokenB")
            .contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"$playerA"}""")
            .`when`().post("/api/v1/friends/requests")
            .then()
            .statusCode(422)
            .body("code", equalTo("PLAYER_NOT_INITIALIZED"))

        // Completing initialization makes playerB searchable by projected username and invitable
        given()
            .header("Authorization", "Bearer $tokenB")
            .header("Idempotency-Key", "packaged-init-b-${UUID.randomUUID()}")
            .contentType(ContentType.JSON)
            .body(initBody)
            .`when`().post("/api/v1/players/me/initialization")
            .then()
            .statusCode(201)
            .body("profile.initialized", equalTo(true))

        // Search and invite playerB by projected username
        given()
            .header("Authorization", "Bearer $tokenA")
            .queryParam("query", "pkg_b_$suffix")
            .`when`().get("/api/v1/players/search")
            .then()
            .statusCode(200)
            .body("totalCount", equalTo(1))
            .body("players[0].player.playerId", equalTo(playerB.toString()))
            .body("players[0].player.username", equalTo("pkg_b_$suffix"))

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

        // Idempotent retry by recipient returns 200 OK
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

        // OpenAPI exposed cleanly without internal PATCH presence flags
        given()
            .`when`().get("/q/openapi")
            .then()
            .statusCode(200)
            .body(containsString("/api/v1/players/me"))
            .body(containsString("/api/v1/players/me/initialization"))
            .body(containsString("/api/v1/friends"))
            .body(not(containsString("displayNamePresent")))
    }
}
