package it.uni.monstertamer.collection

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
@TestProfile(CollectionTestProfile::class)
class CollectionPackagedIT {
    @Test
    fun `packaged collection-team service boots against postgresql and enforces auth ownership and workflows`() {
        given().`when`().get("/q/health/ready").then().statusCode(200)
        given().`when`().get("/api/v1/roster/monsters").then().statusCode(401)
        given().`when`().get("/api/v1/teams/current").then().statusCode(401)

        val playerId = UUID.randomUUID().toString()
        val userToken = TestJwtTokens.sign(subject = playerId, scope = "game:read game:write")
        val profileToken = TestJwtTokens.signService(
            clientId = "player-profile",
            scope = "collection:write",
        )
        val economyToken = TestJwtTokens.signService(
            clientId = "economy-progression",
            scope = "collection:read collection:write",
        )
        val pyrokitId = "51111111-1111-4111-8111-000000000001"
        val aquafinId = "51111111-1111-4111-8111-000000000003"

        // User token cannot invoke internal routes
        given()
            .header("Authorization", "Bearer $userToken")
            .header("Idempotency-Key", "packaged-forbidden")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","speciesIds":["$pyrokitId"]}""")
            .`when`().post("/internal/v1/collection/starters")
            .then()
            .statusCode(403)
            .body("code", equalTo("FORBIDDEN"))

        // Service token cannot invoke public player routes
        given()
            .header("Authorization", "Bearer $profileToken")
            .`when`().get("/api/v1/roster/monsters")
            .then()
            .statusCode(403)
            .body("code", equalTo("FORBIDDEN"))

        // Default starter max-count=1 rejects granting multiple starters
        given()
            .header("Authorization", "Bearer $profileToken")
            .header("Idempotency-Key", "packaged-too-many")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","speciesIds":["$pyrokitId","$aquafinId"]}""")
            .`when`().post("/internal/v1/collection/starters")
            .then()
            .statusCode(400)
            .body("code", equalTo("VALIDATION_FAILED"))

        // Internal single starter grant (token has only collection:write; catalog token is acquired via OIDC client_credentials)
        val starter = given()
            .header("Authorization", "Bearer $profileToken")
            .header("Idempotency-Key", "packaged-init-1")
            .contentType(ContentType.JSON)
            .body("""{"playerId":"$playerId","speciesIds":["$pyrokitId"]}""")
            .`when`().post("/internal/v1/collection/starters")
            .then()
            .statusCode(201)
            .body("monsters", hasSize<Any>(1))
            .extract().response()

        val monster1 = starter.jsonPath().getString("monsters[0].id")

        // Capture a second monster via encounter consequences
        val monster2 = given()
            .header("Authorization", "Bearer $economyToken")
            .contentType(ContentType.JSON)
            .body(
                """
                {
                  "playerId":"$playerId",
                  "encounterId":"${UUID.randomUUID()}",
                  "outcome":"VICTORY",
                  "teamMonsters":[{"ownedMonsterId":"$monster1","remainingHp":95}],
                  "defeatedOpponent":{"speciesId":"$aquafinId","level":1}
                }
                """.trimIndent(),
            )
            .`when`().post("/internal/v1/collection/encounters/consequences")
            .then()
            .statusCode(200)
            .extract().jsonPath().getString("acquiredMonster.id")

        // Player reads roster
        given()
            .header("Authorization", "Bearer $userToken")
            .`when`().get("/api/v1/roster/monsters")
            .then()
            .statusCode(200)
            .body("totalCount", equalTo(2))

        // Player saves team
        given()
            .header("Authorization", "Bearer $userToken")
            .contentType(ContentType.JSON)
            .body("""{"monsterIds":["$monster1","$monster2"],"expectedVersion":0}""")
            .`when`().put("/api/v1/teams/current")
            .then()
            .statusCode(200)
            .body("valid", equalTo(true))
            .body("version", equalTo(1))

        // OpenAPI exposed
        given()
            .`when`().get("/q/openapi")
            .then()
            .statusCode(200)
            .body(containsString("/api/v1/roster/monsters"))
            .body(containsString("/api/v1/teams/current"))
    }
}
