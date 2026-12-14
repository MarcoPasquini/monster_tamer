package it.uni.monstertamer.catalog

import io.quarkus.test.junit.QuarkusIntegrationTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.Test

@QuarkusIntegrationTest
@TestProfile(CatalogTestProfile::class)
class CatalogPackagedIT {
    @Test
    fun `packaged catalog service boots against postgresql and serves authenticated species`() {
        given().`when`().get("/q/health/ready").then().statusCode(200)
        given().`when`().get("/api/v1/catalog/species").then().statusCode(401)

        val token = KeycloakTestTokens.userToken(scope = "game:read")
        val speciesResponse = given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/catalog/species")
            .then()
            .statusCode(200)
            .body("species", hasSize<Any>(12))
            .extract().response()

        val firstImageUrl = speciesResponse.jsonPath().getString("species[0].imageUrl")
        given()
            .`when`().get(firstImageUrl)
            .then()
            .statusCode(200)
            .contentType(containsString("image/svg+xml"))
            .body(containsString("<svg"))

        val firstAsciiArtUrl = speciesResponse.jsonPath().getString("species[0].asciiArtUrl")
        given()
            .`when`().get(firstAsciiArtUrl)
            .then()
            .statusCode(200)
            .contentType(containsString("application/json"))
            .body("schemaVersion", equalTo(1))
            .body("animations.idle.frames", hasSize<Any>(2))

        given()
            .header("Authorization", "Bearer $token")
            .queryParam("attackingType", "WATER")
            .queryParam("defendingType", "FIRE")
            .`when`().get("/api/v1/catalog/type-effectiveness")
            .then()
            .statusCode(200)
            .body("entries[0].multiplier", equalTo(2.0f))

        given()
            .`when`().get("/q/openapi")
            .then()
            .statusCode(200)
            .body(containsString("/api/v1/catalog/species"))
    }
}
