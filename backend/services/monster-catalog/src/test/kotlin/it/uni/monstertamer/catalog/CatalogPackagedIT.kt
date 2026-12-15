package it.uni.monstertamer.catalog

import io.quarkus.test.junit.QuarkusIntegrationTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.Assertions.assertTrue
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
            .body("species", hasSize<Any>(29))
            .extract().response()

        val firstImageUrl = speciesResponse.jsonPath().getString("species[0].imageUrl")
        val imageBytes = given()
            .`when`().get(firstImageUrl)
            .then()
            .statusCode(200)
            .contentType(containsString("image/png"))
            .extract().asByteArray()
        assertTrue(
            imageBytes.size >= 8 &&
                imageBytes[0] == 0x89.toByte() &&
                imageBytes[1] == 0x50.toByte() &&
                imageBytes[2] == 0x4E.toByte() &&
                imageBytes[3] == 0x47.toByte(),
            "Expected valid PNG header for $firstImageUrl",
        )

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
