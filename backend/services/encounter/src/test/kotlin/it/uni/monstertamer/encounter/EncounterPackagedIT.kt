package it.uni.monstertamer.encounter

import io.quarkus.test.junit.QuarkusIntegrationTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.Test
import java.util.UUID

@QuarkusIntegrationTest
@TestProfile(EncounterTestProfile::class)
class EncounterPackagedIT {
    @Test
    fun `packaged encounter jar boots against postgresql and executes option start flight flow`() {
        given().`when`().get("/q/health/ready").then().statusCode(200)
        given().`when`().get("/api/v1/encounters/active").then().statusCode(401)

        val playerId = UUID.randomUUID()
        val token = TestJwtTokens.signedToken(playerId)

        val optionId = given()
            .header("Authorization", "Bearer $token")
            .`when`().post("/api/v1/encounters/options")
            .then()
            .statusCode(200)
            .body("options", hasSize<Any>(1))
            .extract().path<String>("optionGenerationId")

        val encounterId = given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", "pkg-start-1")
            .contentType("application/json")
            .body("""{"optionGenerationId":"$optionId"}""")
            .`when`().post("/api/v1/encounters")
            .then()
            .statusCode(201)
            .body("status", equalTo("ACTIVE"))
            .extract().path<String>("encounterId")

        given()
            .header("Authorization", "Bearer $token")
            .contentType("application/json")
            .body("""{"commandId":"${UUID.randomUUID()}","expectedVersion":1,"type":"FLIGHT"}""")
            .`when`().post("/api/v1/encounters/$encounterId/actions")
            .then()
            .statusCode(200)
            .body("encounter.status", equalTo("FLIGHT"))
            .body("encounter.immediateResult.outcome", equalTo("FLIGHT"))

        given()
            .`when`().get("/q/openapi")
            .then()
            .statusCode(200)
            .body(containsString("/api/v1/encounters"))
    }
}
