package it.uni.monstertamer.catalog

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import it.uni.monstertamer.catalog.adapter.inbound.rest.mapper.CatalogRestMapper
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.endsWith
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.hasItems
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.time.Instant
import java.util.Base64
import java.util.UUID

@QuarkusTest
@TestProfile(CatalogTestProfile::class)
class CatalogApiTest {
    @Test
    fun `species catalog endpoints return seeded species and support valid filtering`() {
        val token = token()

        val allResponse = given()
            .header("Authorization", "Bearer $token")
            .header("X-Correlation-ID", "catalog-species-list")
            .`when`().get("/api/v1/catalog/species")
            .then()
            .statusCode(200)
            .header("X-Correlation-ID", "catalog-species-list")
            .body("species", hasSize<Any>(12))
            .body("species.code", hasItems("pyrokit", "aquafin", "sproutling", "voltclaw", "terragolem", "frostlynx", "puffpaw"))
            .extract().response()

        val imageUrls = allResponse.jsonPath().getList<String>("species.imageUrl")
        imageUrls.forEach { imageUrl ->
            assertTrue(
                IMAGE_URL_PATTERN.matches(imageUrl),
                "Expected full species asset link, got $imageUrl",
            )
            given()
                .`when`().get(imageUrl)
                .then()
                .statusCode(200)
                .contentType(containsString("image/svg+xml"))
                .header("Cache-Control", containsString("immutable"))
                .body(containsString("<svg"))
        }

        val asciiArtUrls = allResponse.jsonPath().getList<String>("species.asciiArtUrl")
        asciiArtUrls.forEach { asciiArtUrl ->
            assertTrue(
                ASCII_ART_URL_PATTERN.matches(asciiArtUrl),
                "Expected full versioned ASCII art link, got $asciiArtUrl",
            )
            given()
                .`when`().get(asciiArtUrl)
                .then()
                .statusCode(200)
                .contentType(containsString("application/json"))
                .header("Cache-Control", containsString("immutable"))
                .body("schemaVersion", equalTo(1))
                .body("views.front.size()", equalTo(7))
                .body("views.back.size()", equalTo(7))
                .body("animations.idle.frames", hasSize<Any>(2))
                .body("animations.idle.frames[0].front", hasSize<Any>(7))
                .body("animations.idle.frames[0].back", hasSize<Any>(7))
        }

        given()
            .header("Authorization", "Bearer $token")
            .queryParam("type", "FIRE")
            .`when`().get("/api/v1/catalog/species")
            .then()
            .statusCode(200)
            .body("species", hasSize<Any>(2))
            .body("species.code", hasItems("pyrokit", "ignisaur"))

        given()
            .header("Authorization", "Bearer $token")
            .queryParam("name", "pyro")
            .`when`().get("/api/v1/catalog/species")
            .then()
            .statusCode(200)
            .body("species", hasSize<Any>(1))
            .body("species[0].code", equalTo("pyrokit"))
            .body("species[0].baseStats.hp", equalTo(95))
            .body("species[0].abilities", hasSize<Any>(4))

        given()
            .header("Authorization", "Bearer $token")
            .queryParam("name", "100%")
            .`when`().get("/api/v1/catalog/species")
            .then()
            .statusCode(200)
            .body("species", hasSize<Any>(0))

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/catalog/species/51111111-1111-4111-8111-000000000001")
            .then()
            .statusCode(200)
            .body("code", equalTo("pyrokit"))
            .body("type", equalTo("FIRE"))
            .body("imageUrl", endsWith("/api/v1/catalog/assets/species/pyrokit.svg"))
            .body("asciiArtUrl", endsWith("/api/v1/catalog/assets/species/pyrokit.ascii.v1.json"))
    }

    @Test
    fun `public species assets endpoint serves immutable sprites and rejects invalid or unknown files`() {
        given()
            .`when`().get("/api/v1/catalog/assets/species/pyrokit.svg")
            .then()
            .statusCode(200)
            .contentType(containsString("image/svg+xml"))
            .header("Cache-Control", equalTo("public, max-age=31536000, immutable"))
            .body(containsString("<svg"))

        given()
            .`when`().get("/api/v1/catalog/assets/species/pyrokit.ascii.v1.json")
            .then()
            .statusCode(200)
            .contentType(containsString("application/json"))
            .header("Cache-Control", equalTo("public, max-age=31536000, immutable"))
            .body("schemaVersion", equalTo(1))
            .body("animations.idle.frames", hasSize<Any>(2))

        given()
            .`when`().get("/api/v1/catalog/assets/species/INVALID_NAME.txt")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .body("code", equalTo("VALIDATION_FAILED"))

        given()
            .`when`().get("/api/v1/catalog/assets/species/unknown-monster.svg")
            .then()
            .statusCode(404)
            .contentType("application/problem+json")
            .body("code", equalTo("RESOURCE_NOT_FOUND"))

        assertEquals(
            "https://cdn.monsters.example.com/species/pyrokit.svg",
            CatalogRestMapper.resolveAssetUrl("https://cdn.monsters.example.com/", "species/pyrokit.svg"),
        )
    }

    @Test
    fun `species catalog rejects invalid filters invalid uuid and unknown species id`() {
        val token = token()

        given()
            .header("Authorization", "Bearer $token")
            .header("X-Correlation-ID", "bad-species-type")
            .queryParam("type", "COSMIC")
            .`when`().get("/api/v1/catalog/species")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .body("code", equalTo("VALIDATION_FAILED"))
            .body("correlationId", equalTo("bad-species-type"))

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/catalog/species/not-a-uuid")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .body("code", equalTo("VALIDATION_FAILED"))

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/catalog/species/${UUID.randomUUID()}")
            .then()
            .statusCode(404)
            .contentType("application/problem+json")
            .body("code", equalTo("SPECIES_NOT_FOUND"))
    }

    @Test
    fun `abilities endpoints return abilities support type filtering and reject invalid inputs`() {
        val token = token()

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/catalog/abilities")
            .then()
            .statusCode(200)
            .body("abilities", hasSize<Any>(21))

        given()
            .header("Authorization", "Bearer $token")
            .queryParam("type", "ELECTRIC")
            .`when`().get("/api/v1/catalog/abilities")
            .then()
            .statusCode(200)
            .body("abilities", hasSize<Any>(3))
            .body("abilities.code", hasItems("spark-fang", "volt-arc", "thunder-crash"))

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/catalog/abilities/a1111111-1111-4111-8111-000000000001")
            .then()
            .statusCode(200)
            .body("code", equalTo("ember-claw"))
            .body("type", equalTo("FIRE"))

        given()
            .header("Authorization", "Bearer $token")
            .queryParam("type", "INVALID")
            .`when`().get("/api/v1/catalog/abilities")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .body("code", equalTo("VALIDATION_FAILED"))

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/catalog/abilities/${UUID.randomUUID()}")
            .then()
            .statusCode(404)
            .contentType("application/problem+json")
            .body("code", equalTo("ABILITY_NOT_FOUND"))
    }

    @Test
    fun `type effectiveness endpoint returns full matrix supports filters and rejects invalid types`() {
        val token = token()

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/catalog/type-effectiveness")
            .then()
            .statusCode(200)
            .body("types", hasSize<Any>(7))
            .body("entries", hasSize<Any>(49))

        given()
            .header("Authorization", "Bearer $token")
            .queryParam("attackingType", "FIRE")
            .queryParam("defendingType", "GRASS")
            .`when`().get("/api/v1/catalog/type-effectiveness")
            .then()
            .statusCode(200)
            .body("entries", hasSize<Any>(1))
            .body("entries[0].multiplier", equalTo(2.0f))

        given()
            .header("Authorization", "Bearer $token")
            .queryParam("attackingType", "FIRE")
            .queryParam("defendingType", "WATER")
            .`when`().get("/api/v1/catalog/type-effectiveness")
            .then()
            .statusCode(200)
            .body("entries", hasSize<Any>(1))
            .body("entries[0].multiplier", equalTo(0.5f))

        given()
            .header("Authorization", "Bearer $token")
            .queryParam("attackingType", "NORMAL")
            .`when`().get("/api/v1/catalog/type-effectiveness")
            .then()
            .statusCode(200)
            .body("entries", hasSize<Any>(7))

        given()
            .header("Authorization", "Bearer $token")
            .queryParam("defendingType", "SHADOW")
            .`when`().get("/api/v1/catalog/type-effectiveness")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .body("code", equalTo("VALIDATION_FAILED"))
    }

    @Test
    fun `catalog endpoints enforce jwt authentication and game read scope`() {
        val paths = listOf(
            "/api/v1/catalog/species",
            "/api/v1/catalog/abilities",
            "/api/v1/catalog/type-effectiveness",
        )
        val invalidTokens = listOf(
            token(expiresAt = Instant.now().minusSeconds(60)),
            token(issuer = "https://attacker.test"),
            token(audience = "another-api"),
            tamper(token()),
        )

        paths.forEach { path ->
            given().`when`().get(path).then().statusCode(401)
            given().header("Authorization", "Bearer not-a-jwt").`when`().get(path).then().statusCode(401)
            invalidTokens.forEach { badToken ->
                given().header("Authorization", "Bearer $badToken").`when`().get(path).then().statusCode(401)
            }
            given()
                .header("Authorization", "Bearer ${token(scope = "game:write")}")
                .`when`().get(path)
                .then()
                .statusCode(403)
                .contentType("application/problem+json")
                .body("code", equalTo("INSUFFICIENT_SCOPE"))
                .header("WWW-Authenticate", containsString("insufficient_scope"))

            // Internal service token must not access public user catalog endpoints
            val serviceToken = token(
                subject = "collection-team",
                clientId = "collection-team",
                audience = "monster-catalog-internal",
                scope = "catalog:read",
            )
            given()
                .header("Authorization", "Bearer $serviceToken")
                .`when`().get(path)
                .then()
                .statusCode(403)
                .contentType("application/problem+json")
                .body("code", equalTo("FORBIDDEN"))
        }
    }

    @Test
    fun `internal species endpoints enforce service client audience scope and caller allowlist`() {
        val internalPaths = listOf(
            "/internal/v1/catalog/species",
            "/internal/v1/catalog/species/51111111-1111-4111-8111-000000000001",
        )
        val forbiddenTokens = listOf(
            // User token with monster-tamer-api audience and game:read/write scopes
            token(scope = "game:read game:write"),
            // Wrong audience
            token(subject = "collection-team", clientId = "collection-team", audience = "monster-tamer-api", scope = "catalog:read"),
            // Wrong scope
            token(subject = "collection-team", clientId = "collection-team", audience = "monster-catalog-internal", scope = "game:read"),
            // Unlisted caller client_id
            token(subject = "other-service", clientId = "other-service", audience = "monster-catalog-internal", scope = "catalog:read"),
        )
        internalPaths.forEach { path ->
            given().`when`().get(path).then().statusCode(401)
            given().header("Authorization", "Bearer not-a-jwt").`when`().get(path).then().statusCode(401)
            given()
                .header(
                    "Authorization",
                    "Bearer ${
                        token(
                            subject = "collection-team",
                            clientId = "collection-team",
                            audience = "monster-catalog-internal",
                            scope = "catalog:read",
                            expiresAt = Instant.now().minusSeconds(60),
                        )
                    }",
                )
                .`when`().get(path)
                .then().statusCode(401)
            forbiddenTokens.forEach { forbidden ->
                given()
                    .header("Authorization", "Bearer $forbidden")
                    .`when`().get(path)
                    .then()
                    .statusCode(403)
                    .contentType("application/problem+json")
                    .body("code", equalTo("FORBIDDEN"))
            }
        }

        val validServiceToken = token(
            subject = "collection-team",
            clientId = "collection-team",
            audience = "monster-catalog-internal",
            scope = "catalog:read",
        )
        given()
            .header("Authorization", "Bearer $validServiceToken")
            .`when`().get("/internal/v1/catalog/species")
            .then()
            .statusCode(200)
            .body("species", hasSize<Any>(12))

        given()
            .header("Authorization", "Bearer $validServiceToken")
            .`when`().get("/internal/v1/catalog/species/51111111-1111-4111-8111-000000000001")
            .then()
            .statusCode(200)
            .body("code", equalTo("pyrokit"))
            .body("imageUrl", endsWith("/api/v1/catalog/assets/species/pyrokit.svg"))
    }

    @Test
    fun `openapi health and metrics endpoints are exposed`() {
        val openApiJson = given()
            .header("Accept", "application/json")
            .`when`().get("/q/openapi")
            .then()
            .statusCode(200)
            .body(containsString("/api/v1/catalog/species"))
            .body(containsString("/api/v1/catalog/assets/species/{fileName}"))
            .body(containsString("/api/v1/catalog/abilities"))
            .body(containsString("/api/v1/catalog/type-effectiveness"))
            .extract().jsonPath()

        val queryRequiredFlags = openApiJson.getList<Boolean>("paths.'/api/v1/catalog/species'.get.parameters.required")
        assertTrue(queryRequiredFlags.all { it != true }, "Query filters must not be marked required in OpenAPI")

        given().`when`().get("/q/health/ready").then().statusCode(200)
        given().`when`().get("/q/metrics").then().statusCode(200)
    }

    private fun token(
        issuer: String = "https://keycloak.test/realms/monster-tamer",
        subject: String = UUID.randomUUID().toString(),
        clientId: String = "monster-tamer-web",
        audience: String = "monster-tamer-api",
        expiresAt: Instant = Instant.now().plusSeconds(300),
        scope: String = "game:read game:write",
    ): String {
        val now = Instant.now()
        val header = base64("""{"alg":"RS256","typ":"at+jwt","kid":"test-key"}""")
        val payload = base64(
            """{"iss":"$issuer","sub":"$subject","aud":["$audience"],"client_id":"$clientId","scope":"$scope","iat":${now.epochSecond},"nbf":${now.epochSecond},"exp":${expiresAt.epochSecond},"jti":"${UUID.randomUUID()}"}""",
        )
        val input = "$header.$payload"
        val signature = Signature.getInstance("SHA256withRSA").apply {
            initSign(testPrivateKey())
            update(input.toByteArray(Charsets.US_ASCII))
        }.sign()
        return "$input.${Base64.getUrlEncoder().withoutPadding().encodeToString(signature)}"
    }

    private fun tamper(token: String): String {
        val parts = token.split('.')
        return "${base64("""{"alg":"RS256","typ":"JWT"}""")}.${parts[1]}.${parts[2]}"
    }

    private fun testPrivateKey(): PrivateKey {
        val encoded = System.getProperty(CatalogTestProfile.PRIVATE_KEY_PROPERTY)
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("\\s".toRegex(), "")
        return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(Base64.getDecoder().decode(encoded)))
    }

    private fun base64(value: String): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(value.toByteArray(Charsets.UTF_8))

    companion object {
        private val IMAGE_URL_PATTERN = Regex("^https?://[^/]+/api/v1/catalog/assets/species/[a-z0-9-]+\\.svg$")
        private val ASCII_ART_URL_PATTERN = Regex(
            "^https?://[^/]+/api/v1/catalog/assets/species/[a-z0-9-]+\\.ascii\\.v[0-9]+\\.json$",
        )
    }
}
