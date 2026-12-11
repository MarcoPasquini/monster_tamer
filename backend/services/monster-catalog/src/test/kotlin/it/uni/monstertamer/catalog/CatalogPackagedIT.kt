package it.uni.monstertamer.catalog

import io.quarkus.test.junit.QuarkusIntegrationTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.Test
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Instant
import java.util.Base64
import java.util.UUID

@QuarkusIntegrationTest
@TestProfile(CatalogTestProfile::class)
class CatalogPackagedIT {
    @Test
    fun `packaged catalog service boots against postgresql and serves authenticated species`() {
        given().`when`().get("/q/health/ready").then().statusCode(200)
        given().`when`().get("/api/v1/catalog/species").then().statusCode(401)

        val token = signedToken()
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

    private fun signedToken(): String {
        val now = Instant.now()
        val exp = now.plusSeconds(300)
        val header = base64("""{"alg":"RS256","typ":"at+jwt","kid":"test-key"}""")
        val payload = base64(
            """{"iss":"https://keycloak.test/realms/monster-tamer","sub":"${UUID.randomUUID()}","aud":["monster-tamer-api"],"client_id":"monster-tamer-web","scope":"game:read","iat":${now.epochSecond},"nbf":${now.epochSecond},"exp":${exp.epochSecond},"jti":"${UUID.randomUUID()}"}""",
        )
        val encoded = System.getProperty(CatalogTestProfile.PRIVATE_KEY_PROPERTY)
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("\\s".toRegex(), "")
        val privateKey = KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(encoded)))
        val input = "$header.$payload"
        val signature = Signature.getInstance("SHA256withRSA").apply {
            initSign(privateKey)
            update(input.toByteArray(Charsets.US_ASCII))
        }.sign()
        return "$input.${Base64.getUrlEncoder().withoutPadding().encodeToString(signature)}"
    }

    private fun base64(value: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(Charsets.UTF_8))
}
