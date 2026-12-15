package it.uni.monstertamer.catalog

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import it.uni.monstertamer.catalog.adapter.inbound.rest.mapper.CatalogRestMapper
import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.endsWith
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.hasItems
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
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
            .body("species", hasSize<Any>(29))
            .body("species.code", hasItems("rospo", "falena", "polve", "chemini", "pallino", "claudio-amodello", "picacciu"))
            .extract().response()

        val imageUrls = allResponse.jsonPath().getList<String>("species.imageUrl")
        imageUrls.forEach { imageUrl ->
            assertTrue(
                IMAGE_URL_PATTERN.matches(imageUrl),
                "Expected full species PNG asset link, got $imageUrl",
            )
            val bytes = given()
                .`when`().get(imageUrl)
                .then()
                .statusCode(200)
                .contentType(containsString("image/png"))
                .header("Cache-Control", containsString("immutable"))
                .extract().asByteArray()
            assertPngSignature(bytes, imageUrl)
        }

        given()
            .header("Authorization", "Bearer $token")
            .queryParam("type", "FIRE")
            .`when`().get("/api/v1/catalog/species")
            .then()
            .statusCode(200)
            .body("species", hasSize<Any>(5))
            .body("species.code", hasItems("polve", "gaviscon", "dossier", "ucunflitt", "odisseo"))

        given()
            .header("Authorization", "Bearer $token")
            .queryParam("name", "rosp")
            .`when`().get("/api/v1/catalog/species")
            .then()
            .statusCode(200)
            .body("species", hasSize<Any>(1))
            .body("species[0].code", equalTo("rospo"))
            .body("species[0].baseStats.hp", equalTo(90))
            .body("species[0].abilities", hasSize<Any>(3))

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
            .body("code", equalTo("rospo"))
            .body("type", equalTo("EARTH"))
            .body("imageUrl", endsWith("/api/v1/catalog/assets/species/rospo.png"))
    }

    @Test
    fun `public species assets endpoint serves immutable sprites and rejects invalid or unknown files`() {
        val bytes = given()
            .`when`().get("/api/v1/catalog/assets/species/rospo.png")
            .then()
            .statusCode(200)
            .contentType(containsString("image/png"))
            .header("Cache-Control", equalTo("public, max-age=31536000, immutable"))
            .extract().asByteArray()
        assertPngSignature(bytes, "/api/v1/catalog/assets/species/rospo.png")

        given()
            .`when`().get("/api/v1/catalog/assets/species/INVALID_NAME.txt")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .body("code", equalTo("VALIDATION_FAILED"))

        given()
            .`when`().get("/api/v1/catalog/assets/species/unknown-monster.png")
            .then()
            .statusCode(404)
            .contentType("application/problem+json")
            .body("code", equalTo("RESOURCE_NOT_FOUND"))

        assertEquals(
            "https://cdn.monsters.example.com/species/rospo.png",
            CatalogRestMapper.resolveAssetUrl("https://cdn.monsters.example.com/", "species/rospo.png"),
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
            .body("abilities", hasSize<Any>(65))

        given()
            .header("Authorization", "Bearer $token")
            .queryParam("type", "ELECTRIC")
            .`when`().get("/api/v1/catalog/abilities")
            .then()
            .statusCode(200)
            .body("abilities", hasSize<Any>(9))
            .body("abilities.code", hasItems("scarica", "hydrogen", "neon-xhigh", "tsmc", "nvidia"))

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/catalog/abilities/a1111111-1111-4111-8111-000000000001")
            .then()
            .statusCode(200)
            .body("code", equalTo("tornado-di-fuoco"))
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
            KeycloakTestTokens.tamperedToken(),
            KeycloakTestTokens.algNoneToken(),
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
            .body("species", hasSize<Any>(29))

        given()
            .header("Authorization", "Bearer $validServiceToken")
            .`when`().get("/internal/v1/catalog/species/51111111-1111-4111-8111-000000000001")
            .then()
            .statusCode(200)
            .body("code", equalTo("rospo"))
            .body("imageUrl", endsWith("/api/v1/catalog/assets/species/rospo.png"))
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
        issuer: String = KeycloakTestTokens.DEFAULT_ISSUER,
        subject: String = UUID.randomUUID().toString(),
        clientId: String = KeycloakTestTokens.DEFAULT_USER_CLIENT_ID,
        audience: String = KeycloakTestTokens.DEFAULT_USER_AUDIENCE,
        expiresAt: Instant = Instant.now().plusSeconds(300),
        scope: String = "game:read game:write",
    ): String = KeycloakTestTokens.userToken(
        subject = subject,
        issuer = issuer,
        audience = audience,
        clientId = clientId,
        scope = scope,
        expiresAt = expiresAt,
    )

    private fun assertPngSignature(bytes: ByteArray, source: String) {
        assertTrue(
            bytes.size >= 8 &&
                bytes[0] == 0x89.toByte() &&
                bytes[1] == 0x50.toByte() &&
                bytes[2] == 0x4E.toByte() &&
                bytes[3] == 0x47.toByte(),
            "Expected valid PNG header for $source",
        )
    }

    companion object {
        private val IMAGE_URL_PATTERN = Regex("^https?://[^/]+/api/v1/catalog/assets/species/[a-z0-9-]+\\.png$")
    }
}
