package it.uni.monstertamer.serviceauth

import io.quarkus.test.common.QuarkusTestResourceLifecycleManager
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.QuarkusTestProfile
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import io.vertx.core.json.JsonArray
import io.vertx.core.json.JsonObject
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.equalTo
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.testcontainers.containers.GenericContainer
import org.testcontainers.containers.wait.strategy.Wait
import org.testcontainers.utility.MountableFile
import java.net.URI
import java.net.URLDecoder
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.nio.ByteBuffer
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.time.Instant
import java.util.Base64
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class KeycloakContainerResource : QuarkusTestResourceLifecycleManager {
    private var container: GenericContainer<*>? = null
    private var tempRealmFile: Path? = null

    override fun start(): Map<String, String> {
        val repoRoot = findRepoRoot()
        val realmSource = repoRoot.resolve("infra/keycloak/realm/monster-tamer.json")
        val themesDir = repoRoot.resolve("infra/keycloak/themes")
        val realmJson = Files.readString(realmSource, StandardCharsets.UTF_8)
        check(realmJson.contains(""""sslRequired": "external"""")) {
            "Production realm must keep sslRequired=external"
        }
        val testRealmFile = Files.createTempFile("monster-tamer-test-realm-", ".json")
        Files.writeString(
            testRealmFile,
            realmJson.replace(""""sslRequired": "external"""", """"sslRequired": "none""""),
            StandardCharsets.UTF_8,
        )
        tempRealmFile = testRealmFile

        val keycloak = GenericContainer("quay.io/keycloak/keycloak:26.8.4")
            .withExposedPorts(HTTP_PORT, MANAGEMENT_PORT)
            .withEnv("KC_BOOTSTRAP_ADMIN_USERNAME", ADMIN_USERNAME)
            .withEnv("KC_BOOTSTRAP_ADMIN_PASSWORD", ADMIN_PASSWORD)
            .withEnv("KC_HEALTH_ENABLED", "true")
            .withCopyFileToContainer(
                MountableFile.forHostPath(testRealmFile, OCTAL_WORLD_READABLE),
                "/opt/keycloak/data/import/monster-tamer.json",
            )
            .withCopyFileToContainer(
                MountableFile.forHostPath(themesDir),
                "/opt/keycloak/themes",
            )
            .withCommand("start-dev", "--import-realm", "--http-port=$HTTP_PORT", "--health-enabled=true")
            .waitingFor(
                Wait.forHttp("/health/ready")
                    .forPort(MANAGEMENT_PORT)
                    .forStatusCode(200)
                    .withStartupTimeout(Duration.ofMinutes(3)),
            )
        keycloak.start()
        container = keycloak

        val baseUrl = "http://${keycloak.host}:${keycloak.getMappedPort(HTTP_PORT)}"
        val realmUrl = "$baseUrl/realms/$REALM"
        val http = HttpClient.newHttpClient()
        val adminToken = obtainAdminToken(http, baseUrl)

        setClientSecret(http, baseUrl, adminToken, "collection-team", COLLECTION_CLIENT_SECRET)
        setClientSecret(http, baseUrl, adminToken, "economy-progression", ECONOMY_CLIENT_SECRET)
        setClientSecret(http, baseUrl, adminToken, "player-profile", PROFILE_CLIENT_SECRET)
        setClientSecret(http, baseUrl, adminToken, "encounter", ENCOUNTER_CLIENT_SECRET)
        val userId = createTestUser(http, baseUrl, adminToken)

        System.setProperty(KEYCLOAK_BASE_URL_PROPERTY, baseUrl)
        System.setProperty(TEST_USER_ID_PROPERTY, userId)

        return mapOf(
            "KEYCLOAK_AUTH_SERVER_URL" to realmUrl,
            "KEYCLOAK_SERVICE_CLIENT_SECRET" to ECONOMY_CLIENT_SECRET,
            "quarkus.oidc.auth-server-url" to realmUrl,
            "quarkus.oidc.discovery-enabled" to "false",
            "quarkus.oidc.jwks-path" to "/protocol/openid-connect/certs",
            "quarkus.oidc.token.issuer" to realmUrl,
            "quarkus.oidc.token.audience" to listOf(
                "monster-tamer-api",
                "monster-catalog-internal",
                "collection-team-internal",
                "economy-progression-internal",
            ).joinToString(","),
            "quarkus.oidc-client.client-id" to "economy-progression",
            "quarkus.oidc-client.scopes" to "collection:read collection:write",
            "quarkus.rest-client.test-internal.url" to "http://localhost:8081",
        )
    }

    override fun stop() {
        container?.stop()
        container = null
        tempRealmFile?.let { Files.deleteIfExists(it) }
        tempRealmFile = null
    }

    private fun findRepoRoot(): Path {
        var dir: Path? = Paths.get("").toAbsolutePath()
        while (dir != null) {
            if (Files.exists(dir.resolve("infra/keycloak/realm/monster-tamer.json"))) {
                return dir
            }
            dir = dir.parent
        }
        error("Could not locate infra/keycloak/realm/monster-tamer.json from ${Paths.get("").toAbsolutePath()}")
    }

    private fun obtainAdminToken(http: HttpClient, baseUrl: String): String {
        val form = formEncode(
            mapOf(
                "grant_type" to "password",
                "client_id" to "admin-cli",
                "username" to ADMIN_USERNAME,
                "password" to ADMIN_PASSWORD,
            ),
        )
        val request = HttpRequest.newBuilder(URI.create("$baseUrl/realms/master/protocol/openid-connect/token"))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(form))
            .build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        check(response.statusCode() == 200) {
            "Admin token request failed: ${response.statusCode()} ${response.body()}"
        }
        return JsonObject(response.body()).getString("access_token")
    }

    private fun setClientSecret(
        http: HttpClient,
        baseUrl: String,
        adminToken: String,
        clientId: String,
        secret: String,
    ) {
        val lookupReq = HttpRequest.newBuilder(
            URI.create("$baseUrl/admin/realms/$REALM/clients?clientId=${urlEncode(clientId)}"),
        )
            .header("Authorization", "Bearer $adminToken")
            .GET()
            .build()
        val lookupRes = http.send(lookupReq, HttpResponse.BodyHandlers.ofString())
        check(lookupRes.statusCode() == 200) { "Failed to lookup client $clientId: ${lookupRes.statusCode()}" }
        val clients = JsonArray(lookupRes.body())
        check(clients.size() == 1) { "Expected exactly one Keycloak client '$clientId', got ${clients.size()}" }
        val clientJson = clients.getJsonObject(0)
        val id = clientJson.getString("id")
        clientJson.put("secret", secret)

        val updateReq = HttpRequest.newBuilder(URI.create("$baseUrl/admin/realms/$REALM/clients/$id"))
            .header("Authorization", "Bearer $adminToken")
            .header("Content-Type", "application/json")
            .PUT(HttpRequest.BodyPublishers.ofString(clientJson.encode()))
            .build()
        val updateRes = http.send(updateReq, HttpResponse.BodyHandlers.ofString())
        check(updateRes.statusCode() in 200..299) {
            "Failed to set secret for client $clientId: ${updateRes.statusCode()} ${updateRes.body()}"
        }
    }

    private fun createTestUser(http: HttpClient, baseUrl: String, adminToken: String): String {
        val groupsReq = HttpRequest.newBuilder(URI.create("$baseUrl/admin/realms/$REALM/groups"))
            .header("Authorization", "Bearer $adminToken")
            .GET()
            .build()
        val groupsRes = http.send(groupsReq, HttpResponse.BodyHandlers.ofString())
        check(groupsRes.statusCode() == 200) { "Failed to query realm groups: ${groupsRes.statusCode()}" }
        check(JsonArray(groupsRes.body()).isEmpty) {
            "Realm must not define clan or other groups, got: ${groupsRes.body()}"
        }

        val userPayload = JsonObject()
            .put("username", TEST_USERNAME)
            .put("email", "$TEST_USERNAME@example.test")
            .put("firstName", "Ash")
            .put("lastName", "Ketchum")
            .put("enabled", true)
            .put("emailVerified", true)
            .put("requiredActions", JsonArray())
            .put(
                "credentials",
                JsonArray().add(
                    JsonObject()
                        .put("type", "password")
                        .put("value", TEST_USER_PASSWORD)
                        .put("temporary", false),
                ),
            )

        val createUserReq = HttpRequest.newBuilder(URI.create("$baseUrl/admin/realms/$REALM/users"))
            .header("Authorization", "Bearer $adminToken")
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(userPayload.encode()))
            .build()
        val createUserRes = http.send(createUserReq, HttpResponse.BodyHandlers.ofString())
        check(createUserRes.statusCode() == 201) {
            "Failed to create Keycloak test user: ${createUserRes.statusCode()} ${createUserRes.body()}"
        }
        val userId = createUserRes.headers().firstValue("Location").orElseThrow().substringAfterLast('/')

        // Keycloak applies default required actions when creating a user; clear them on the pre-verified test fixture.
        val clearActionsReq = HttpRequest.newBuilder(URI.create("$baseUrl/admin/realms/$REALM/users/$userId"))
            .header("Authorization", "Bearer $adminToken")
            .header("Content-Type", "application/json")
            .PUT(
                HttpRequest.BodyPublishers.ofString(
                    JsonObject()
                        .put("emailVerified", true)
                        .put("requiredActions", JsonArray())
                        .encode(),
                ),
            )
            .build()
        val clearActionsRes = http.send(clearActionsReq, HttpResponse.BodyHandlers.ofString())
        check(clearActionsRes.statusCode() in 200..299) {
            "Failed to finalize pre-verified test user: ${clearActionsRes.statusCode()} ${clearActionsRes.body()}"
        }

        return userId
    }

    companion object {
        const val REALM = "monster-tamer"
        const val KEYCLOAK_BASE_URL_PROPERTY = "serviceauth.it.keycloak.base-url"
        const val TEST_USER_ID_PROPERTY = "serviceauth.it.keycloak.user-id"
        const val COLLECTION_CLIENT_SECRET = "it-collection-team-secret"
        const val ECONOMY_CLIENT_SECRET = "it-economy-progression-secret"
        const val PROFILE_CLIENT_SECRET = "it-player-profile-secret"
        const val ENCOUNTER_CLIENT_SECRET = "it-encounter-service-secret"
        const val TEST_USERNAME = "ash_ketchum"
        const val TEST_USER_PASSWORD = "correct-horse-battery-staple"
        internal const val ADMIN_USERNAME = "admin"
        internal const val ADMIN_PASSWORD = "it-admin-password"
        private const val HTTP_PORT = 8080
        private const val MANAGEMENT_PORT = 9000
        private const val OCTAL_WORLD_READABLE = 420 // 0644
    }
}

class KeycloakContainerTestProfile : QuarkusTestProfile {
    override fun testResources(): List<QuarkusTestProfile.TestResourceEntry> =
        listOf(QuarkusTestProfile.TestResourceEntry(KeycloakContainerResource::class.java))
}

@QuarkusTest
@TestProfile(KeycloakContainerTestProfile::class)
class KeycloakOidcIntegrationIT {
    private val http: HttpClient = HttpClient.newHttpClient()

    @Test
    fun `oidc client filter acquires live keycloak service token using centralized defaults and passes jwks verification`() {
        given()
            .`when`().get("/test/outbound/service")
            .then()
            .statusCode(200)
            .body(equalTo("economy-progression"))
    }

    @Test
    fun `keycloak confidential service clients enforce strict per-scope audience isolation and reject invalid requests`() {
        val collectionToken = requestServiceToken(
            clientId = "collection-team",
            clientSecret = KeycloakContainerResource.COLLECTION_CLIENT_SECRET,
            scope = "catalog:read",
        )
        assertServiceClaims(
            token = collectionToken,
            expectedClientId = "collection-team",
            requiredAudience = "monster-catalog-internal",
            forbiddenAudiences = listOf("collection-team-internal", "economy-progression-internal", "monster-tamer-api"),
            requiredScopes = setOf("catalog:read"),
            forbiddenScopes = setOf("collection:write", "economy:write"),
        )

        val economyToken = requestServiceToken(
            clientId = "economy-progression",
            clientSecret = KeycloakContainerResource.ECONOMY_CLIENT_SECRET,
            scope = "collection:read collection:write",
        )
        assertServiceClaims(
            token = economyToken,
            expectedClientId = "economy-progression",
            requiredAudience = "collection-team-internal",
            forbiddenAudiences = listOf("monster-catalog-internal", "economy-progression-internal", "monster-tamer-api"),
            requiredScopes = setOf("collection:read", "collection:write"),
            forbiddenScopes = setOf("catalog:read", "economy:write"),
        )

        // Single player-profile client obtains disjoint tokens for Collection vs Economy via optional scopes
        val profileCollectionToken = requestServiceToken(
            clientId = "player-profile",
            clientSecret = KeycloakContainerResource.PROFILE_CLIENT_SECRET,
            scope = "collection:write",
        )
        assertServiceClaims(
            token = profileCollectionToken,
            expectedClientId = "player-profile",
            requiredAudience = "collection-team-internal",
            forbiddenAudiences = listOf("economy-progression-internal", "monster-catalog-internal", "monster-tamer-api"),
            requiredScopes = setOf("collection:write"),
            forbiddenScopes = setOf("economy:write", "catalog:read"),
        )

        val profileEconomyToken = requestServiceToken(
            clientId = "player-profile",
            clientSecret = KeycloakContainerResource.PROFILE_CLIENT_SECRET,
            scope = "economy:write",
        )
        assertServiceClaims(
            token = profileEconomyToken,
            expectedClientId = "player-profile",
            requiredAudience = "economy-progression-internal",
            forbiddenAudiences = listOf("collection-team-internal", "monster-catalog-internal", "monster-tamer-api"),
            requiredScopes = setOf("economy:write"),
            forbiddenScopes = setOf("collection:write", "catalog:read"),
        )

        val encounterToken = requestServiceToken(
            clientId = "encounter",
            clientSecret = KeycloakContainerResource.ENCOUNTER_CLIENT_SECRET,
            scope = "collection:read",
        )
        assertServiceClaims(
            token = encounterToken,
            expectedClientId = "encounter",
            requiredAudience = "collection-team-internal",
            forbiddenAudiences = listOf("monster-catalog-internal", "economy-progression-internal", "monster-tamer-api"),
            requiredScopes = setOf("collection:read"),
            forbiddenScopes = setOf("collection:write", "catalog:read", "economy:write"),
        )

        // Enforce @RequireServiceClient across all internal target endpoints against live Keycloak JWKS
        given().header("Authorization", "Bearer $collectionToken")
            .`when`().get("/test/internal/catalog").then().statusCode(200).body(equalTo("collection-team"))
        given().header("Authorization", "Bearer $collectionToken")
            .`when`().get("/test/internal/collection-read").then().statusCode(403)
        given().header("Authorization", "Bearer $collectionToken")
            .`when`().get("/test/internal/collection-write").then().statusCode(403)
        given().header("Authorization", "Bearer $collectionToken")
            .`when`().get("/test/internal/economy").then().statusCode(403)
        given().header("Authorization", "Bearer $collectionToken")
            .`when`().get("/test/game").then().statusCode(403)

        given().header("Authorization", "Bearer $economyToken")
            .`when`().get("/test/internal/collection-read").then().statusCode(200).body(equalTo("economy-progression"))
        given().header("Authorization", "Bearer $economyToken")
            .`when`().get("/test/internal/collection-write").then().statusCode(200).body(equalTo("economy-progression"))
        given().header("Authorization", "Bearer $economyToken")
            .`when`().get("/test/internal/catalog").then().statusCode(403)
        given().header("Authorization", "Bearer $economyToken")
            .`when`().get("/test/internal/economy").then().statusCode(403)
        given().header("Authorization", "Bearer $economyToken")
            .`when`().get("/test/game").then().statusCode(403)

        given().header("Authorization", "Bearer $profileCollectionToken")
            .`when`().get("/test/internal/collection-write").then().statusCode(200).body(equalTo("player-profile"))
        given().header("Authorization", "Bearer $profileCollectionToken")
            .`when`().get("/test/internal/collection-read").then().statusCode(403)
        given().header("Authorization", "Bearer $profileCollectionToken")
            .`when`().get("/test/internal/economy").then().statusCode(403)

        given().header("Authorization", "Bearer $profileEconomyToken")
            .`when`().get("/test/internal/economy").then().statusCode(200).body(equalTo("player-profile"))
        given().header("Authorization", "Bearer $profileEconomyToken")
            .`when`().get("/test/internal/collection-write").then().statusCode(403)

        given().header("Authorization", "Bearer $encounterToken")
            .`when`().get("/test/internal/collection-read").then().statusCode(200).body(equalTo("encounter"))
        given().header("Authorization", "Bearer $encounterToken")
            .`when`().get("/test/internal/collection-write").then().statusCode(403)
        given().header("Authorization", "Bearer $encounterToken")
            .`when`().get("/test/internal/catalog").then().statusCode(403)
        given().header("Authorization", "Bearer $encounterToken")
            .`when`().get("/test/internal/economy").then().statusCode(403)
        given().header("Authorization", "Bearer $encounterToken")
            .`when`().get("/test/game").then().statusCode(403)

        // Invalid secret -> 401; unauthorized optional scope -> 400 invalid_scope
        val badSecretRes = postTokenEndpoint(
            form = mapOf("grant_type" to "client_credentials", "scope" to "catalog:read"),
            basicAuth = "collection-team:wrong-secret",
        )
        assertEquals(401, badSecretRes.statusCode())

        val badScopeCollection = postTokenEndpoint(
            form = mapOf("grant_type" to "client_credentials", "scope" to "catalog:read collection:write"),
            basicAuth = "collection-team:${KeycloakContainerResource.COLLECTION_CLIENT_SECRET}",
        )
        assertEquals(400, badScopeCollection.statusCode())
        assertEquals("invalid_scope", JsonObject(badScopeCollection.body()).getString("error"))

        val badScopeProfile = postTokenEndpoint(
            form = mapOf("grant_type" to "client_credentials", "scope" to "catalog:read"),
            basicAuth = "player-profile:${KeycloakContainerResource.PROFILE_CLIENT_SECRET}",
        )
        assertEquals(400, badScopeProfile.statusCode())
        assertEquals("invalid_scope", JsonObject(badScopeProfile.body()).getString("error"))

        val badScopeEncounter = postTokenEndpoint(
            form = mapOf("grant_type" to "client_credentials", "scope" to "collection:write"),
            basicAuth = "encounter:${KeycloakContainerResource.ENCOUNTER_CLIENT_SECRET}",
        )
        assertEquals(400, badScopeEncounter.statusCode())
        assertEquals("invalid_scope", JsonObject(badScopeEncounter.body()).getString("error"))
    }

    @Test
    fun `pkce user login emits verified claims enforces scopes isolates internal routes and rotates refresh tokens`() {
        val expectedUserId = System.getProperty(KeycloakContainerResource.TEST_USER_ID_PROPERTY)
        val tokens = authenticateUserViaPkce(
            username = KeycloakContainerResource.TEST_USERNAME,
            password = KeycloakContainerResource.TEST_USER_PASSWORD,
        )
        val accessToken = tokens.getString("access_token")
        val refreshToken = tokens.getString("refresh_token")
        assertNotNull(accessToken)
        assertNotNull(refreshToken)

        // Verify live Keycloak user token on @RequireGameAccess endpoints and absence of clan claims
        val accessClaims = decodeJwtPayload(accessToken)
        assertFalse(accessClaims.containsKey("groups"), "User JWT must not contain clan groups: $accessClaims")
        assertFalse(accessClaims.containsKey("realm_access"), "User JWT must not contain clan realm roles: $accessClaims")

        given().header("Authorization", "Bearer $accessToken")
            .`when`().get("/test/game")
            .then()
            .statusCode(200)
            .body(equalTo("$expectedUserId|${KeycloakContainerResource.TEST_USERNAME}"))

        given().header("Authorization", "Bearer $accessToken")
            .`when`().post("/test/game/both-scopes")
            .then()
            .statusCode(200)
            .body(equalTo(expectedUserId))

        // Outbound @AccessToken propagation forwards live Keycloak user JWT unchanged
        given().header("Authorization", "Bearer $accessToken")
            .`when`().get("/test/outbound/user")
            .then()
            .statusCode(200)
            .body(equalTo(accessToken))

        // User tokens must be rejected on all @RequireServiceClient internal endpoints
        given().header("Authorization", "Bearer $accessToken")
            .`when`().get("/test/internal/catalog").then().statusCode(403)
        given().header("Authorization", "Bearer $accessToken")
            .`when`().get("/test/internal/collection-write").then().statusCode(403)
        given().header("Authorization", "Bearer $accessToken")
            .`when`().get("/test/internal/economy").then().statusCode(403)

        // Narrow scope on refresh_token grant to read-only -> GET succeeds, POST returns 403 INSUFFICIENT_SCOPE
        val narrowedRes = postTokenEndpoint(
            form = mapOf(
                "grant_type" to "refresh_token",
                "client_id" to "monster-tamer-web",
                "refresh_token" to refreshToken,
                "scope" to "openid game:read",
            ),
        )
        assertEquals(200, narrowedRes.statusCode(), narrowedRes.body())
        val narrowedToken = JsonObject(narrowedRes.body()).getString("access_token")

        given().header("Authorization", "Bearer $narrowedToken")
            .`when`().get("/test/game").then().statusCode(200)
        given().header("Authorization", "Bearer $narrowedToken")
            .`when`().post("/test/game")
            .then()
            .statusCode(403)
            .header("WWW-Authenticate", containsString("scope=\"game:write\""))
            .body(equalTo("INSUFFICIENT_SCOPE:game:write"))

        // Replaying the rotated refresh token must fail with 400 invalid_grant
        val replayRes = postTokenEndpoint(
            form = mapOf(
                "grant_type" to "refresh_token",
                "client_id" to "monster-tamer-web",
                "refresh_token" to refreshToken,
            ),
        )
        assertEquals(400, replayRes.statusCode())
        assertEquals("invalid_grant", JsonObject(replayRes.body()).getString("error"))
    }

    @Test
    fun `declarative user profile hides firstName and lastName from registration and rejects duplicate or invalid signups`() {
        val baseUrl = System.getProperty(KeycloakContainerResource.KEYCLOAK_BASE_URL_PROPERTY)
        val adminToken = obtainAdminToken(baseUrl)

        // Verify Keycloak Declarative User Profile removes firstName/lastName from user registration
        val profileRes = adminGet(baseUrl, adminToken, "/users/profile")
        assertEquals(200, profileRes.statusCode(), profileRes.body())
        val profileAttributes = JsonObject(profileRes.body())
            .getJsonArray("attributes")
            .map { it as JsonObject }
            .associateBy { it.getString("name") }

        val emailAttr = requireNotNull(profileAttributes["email"]) { "email attribute missing from User Profile" }
        assertTrue(
            emailAttr.getJsonObject("required")?.getJsonArray("roles")?.contains("user") == true,
            "email must remain required for self-registering users: $emailAttr",
        )
        for (hiddenName in listOf("firstName", "lastName")) {
            val attr = requireNotNull(profileAttributes[hiddenName]) { "$hiddenName attribute missing from User Profile" }
            val requiredRoles = attr.getJsonObject("required")?.getJsonArray("roles")?.list.orEmpty()
            assertTrue(requiredRoles.isEmpty(), "$hiddenName must not be required: $attr")
            val permissions = attr.getJsonObject("permissions")
            assertEquals(listOf("admin"), permissions?.getJsonArray("view")?.list, "$hiddenName view must be admin-only")
            assertEquals(listOf("admin"), permissions?.getJsonArray("edit")?.list, "$hiddenName edit must be admin-only")
        }

        // Open hosted registration page and verify firstName/lastName inputs are absent (US-01)
        val browser = PkceBrowserSession(baseUrl)
        var page = openRegistrationPage(browser)
        var registerForm = extractForm(page, "kc-register-form")
        assertTrue("username" in registerForm.inputNames, "Expected username input in ${registerForm.inputNames}")
        assertTrue("email" in registerForm.inputNames, "Expected email input in ${registerForm.inputNames}")
        assertTrue("password" in registerForm.inputNames, "Expected password input in ${registerForm.inputNames}")
        assertTrue("password-confirm" in registerForm.inputNames, "Expected password-confirm input in ${registerForm.inputNames}")
        assertFalse("firstName" in registerForm.inputNames, "firstName must not be rendered on registration form")
        assertFalse("lastName" in registerForm.inputNames, "lastName must not be rendered on registration form")

        // US-01 Case 2: duplicate username is rejected
        page = browser.submitForm(
            registerForm,
            mapOf(
                "username" to KeycloakContainerResource.TEST_USERNAME,
                "email" to "duplicate-username@example.test",
                "password" to "valid-password-1234",
                "password-confirm" to "valid-password-1234",
            ),
        )
        assertEquals(200, page.statusCode, "Duplicate username must stay on registration form")
        registerForm = extractForm(page, "kc-register-form")
        assertTrue(
            page.body.contains("aria-invalid=\"true\"") || page.body.contains("input-error-username"),
            "Expected validation error for duplicate username",
        )
        assertEquals(0, findUsersByEmail(baseUrl, adminToken, "duplicate-username@example.test").size())

        // US-01 Case 2: duplicate email is rejected
        page = browser.submitForm(
            registerForm,
            mapOf(
                "username" to "duplicate_email_tamer",
                "email" to "${KeycloakContainerResource.TEST_USERNAME}@example.test",
                "password" to "valid-password-1234",
                "password-confirm" to "valid-password-1234",
            ),
        )
        assertEquals(200, page.statusCode, "Duplicate email must stay on registration form")
        registerForm = extractForm(page, "kc-register-form")
        assertTrue(
            page.body.contains("aria-invalid=\"true\"") || page.body.contains("input-error-email"),
            "Expected validation error for duplicate email",
        )
        assertEquals(0, findUsersByUsername(baseUrl, adminToken, "duplicate_email_tamer").size())

        // US-01 Case 3: empty fields are rejected
        page = browser.submitForm(
            registerForm,
            mapOf("username" to "", "email" to "", "password" to "", "password-confirm" to ""),
        )
        assertEquals(200, page.statusCode, "Empty registration form must be rejected")
        registerForm = extractForm(page, "kc-register-form")
        assertTrue(page.body.contains("aria-invalid=\"true\""), "Expected validation error for empty registration")

        // US-01 Case 3: invalid email format is rejected
        page = browser.submitForm(
            registerForm,
            mapOf(
                "username" to "invalid_email_tamer",
                "email" to "not-a-valid-email",
                "password" to "valid-password-1234",
                "password-confirm" to "valid-password-1234",
            ),
        )
        assertEquals(200, page.statusCode, "Invalid email format must be rejected")
        registerForm = extractForm(page, "kc-register-form")
        assertTrue(
            page.body.contains("aria-invalid=\"true\"") || page.body.contains("input-error-email"),
            "Expected validation error for invalid email",
        )
        assertEquals(0, findUsersByUsername(baseUrl, adminToken, "invalid_email_tamer").size())

        // US-01 Case 3: password shorter than realm minimum (12 chars) is rejected
        page = browser.submitForm(
            registerForm,
            mapOf(
                "username" to "short_pass_tamer",
                "email" to "short-pass@example.test",
                "password" to "short123",
                "password-confirm" to "short123",
            ),
        )
        assertEquals(200, page.statusCode, "Short password must be rejected by password policy")
        registerForm = extractForm(page, "kc-register-form")
        assertTrue(
            page.body.contains("aria-invalid=\"true\"") || page.body.contains("input-error-password"),
            "Expected password-policy error for short password",
        )
        assertEquals(0, findUsersByUsername(baseUrl, adminToken, "short_pass_tamer").size())

        // US-01 Case 3: password matching username is rejected by realm notUsername() policy
        page = browser.submitForm(
            registerForm,
            mapOf(
                "username" to "same_as_pass_tamer",
                "email" to "same-as-pass@example.test",
                "password" to "same_as_pass_tamer",
                "password-confirm" to "same_as_pass_tamer",
            ),
        )
        assertEquals(200, page.statusCode, "Password equal to username must be rejected by password policy")
        registerForm = extractForm(page, "kc-register-form")
        assertEquals(0, findUsersByUsername(baseUrl, adminToken, "same_as_pass_tamer").size())

        // US-01 Case 3: mismatched password confirmation is rejected
        page = browser.submitForm(
            registerForm,
            mapOf(
                "username" to "mismatch_pass_tamer",
                "email" to "mismatch-pass@example.test",
                "password" to "valid-password-1234",
                "password-confirm" to "different-password-5678",
            ),
        )
        assertEquals(200, page.statusCode, "Mismatched password confirmation must be rejected")
        extractForm(page, "kc-register-form")
        assertEquals(0, findUsersByUsername(baseUrl, adminToken, "mismatch_pass_tamer").size())
    }

    @Test
    fun `hosted registration without firstName enrolls totp and login rejects invalid credentials and invalid otp`() {
        val baseUrl = System.getProperty(KeycloakContainerResource.KEYCLOAK_BASE_URL_PROPERTY)
        val adminToken = obtainAdminToken(baseUrl)
        val username = "misty_${UUID.randomUUID().toString().substring(0, 8)}"
        val email = "$username@example.test"
        val password = "cerulean-gym-leader"

        // US-01 Case 1: register using only username, email and password (no firstName/lastName)
        val registrationBrowser = PkceBrowserSession(baseUrl)
        val registerPage = openRegistrationPage(registrationBrowser)
        val registerForm = extractForm(registerPage, "kc-register-form")
        assertFalse("firstName" in registerForm.inputNames)
        assertFalse("lastName" in registerForm.inputNames)

        var totpPage = registrationBrowser.submitForm(
            registerForm,
            mapOf(
                "username" to username,
                "email" to email,
                "password" to password,
                "password-confirm" to password,
            ),
        )
        assertEquals(200, totpPage.statusCode, "Expected CONFIGURE_TOTP step after registration")
        var totpForm = extractForm(totpPage, "kc-totp-settings-form")
        val initialSecret = requireNotNull(totpForm.hiddenFields["totpSecret"]) {
            "Expected totpSecret hidden input on CONFIGURE_TOTP page"
        }

        // Confirm account was persisted without firstName/lastName and requires CONFIGURE_TOTP (not VERIFY_EMAIL)
        val createdUsers = findUsersByUsername(baseUrl, adminToken, username)
        assertEquals(1, createdUsers.size(), "Expected newly registered user in Keycloak")
        val createdUser = createdUsers.getJsonObject(0)
        assertTrue(createdUser.getString("firstName").isNullOrBlank())
        assertTrue(createdUser.getString("lastName").isNullOrBlank())
        val requiredActions = createdUser.getJsonArray("requiredActions")?.map { it.toString() }?.toSet().orEmpty()
        assertTrue("CONFIGURE_TOTP" in requiredActions, "Expected CONFIGURE_TOTP in $requiredActions")
        assertFalse("VERIFY_EMAIL" in requiredActions, "VERIFY_EMAIL must not be required on registration")

        // Reject invalid TOTP code during setup
        val invalidSetupCode = invalidTotpCode(initialSecret, currentTotpStep())
        totpPage = registrationBrowser.submitForm(
            totpForm,
            mapOf("totp" to invalidSetupCode, "userLabel" to "it-device"),
        )
        assertEquals(200, totpPage.statusCode, "Invalid TOTP setup code must stay on CONFIGURE_TOTP form")
        totpForm = extractForm(totpPage, "kc-totp-settings-form")
        val activeSecret = requireNotNull(totpForm.hiddenFields["totpSecret"]) {
            "Expected totpSecret hidden input after invalid TOTP setup attempt"
        }

        // Complete TOTP enrollment with valid RFC 6238 HMAC-SHA256 code
        val enrollStep = currentTotpStep()
        val enrollCode = generateTotpHmacSha256(activeSecret, enrollStep)
        val enrolledRes = registrationBrowser.submitForm(
            totpForm,
            mapOf("totp" to enrollCode, "userLabel" to "it-device"),
        )
        val enrolledTokens = exchangeCallbackForTokens(registrationBrowser, enrolledRes)
        assertEquals(username, decodeJwtPayload(enrolledTokens.getString("access_token")).getString("preferred_username"))

        // US-02 Case 2: fresh session rejects nonexistent user, wrong password, and wrong TOTP code
        val loginBrowser = PkceBrowserSession(baseUrl)
        var loginPage = loginBrowser.get(loginBrowser.authorizationUri())
        assertEquals(200, loginPage.statusCode)
        var loginForm = extractForm(loginPage, "kc-form-login")

        // 1. Nonexistent username
        loginPage = loginBrowser.submitForm(
            loginForm,
            mapOf("username" to "nonexistent_tamer_xyz", "password" to "wrong-password-123"),
        )
        assertEquals(200, loginPage.statusCode, "Nonexistent user login must be denied")
        loginForm = extractForm(loginPage, "kc-form-login")
        assertTrue(
            loginPage.body.contains("aria-invalid=\"true\"") || loginPage.body.contains("input-error"),
            "Expected authentication error for nonexistent user",
        )

        // 2. Existing username with wrong password (single failure on TEST_USERNAME to avoid quick-login lockout)
        loginPage = loginBrowser.submitForm(
            loginForm,
            mapOf("username" to KeycloakContainerResource.TEST_USERNAME, "password" to "wrong-password-123"),
        )
        assertEquals(200, loginPage.statusCode, "Wrong password for existing username must be denied")
        loginForm = extractForm(loginPage, "kc-form-login")
        assertTrue(
            loginPage.body.contains("aria-invalid=\"true\"") || loginPage.body.contains("input-error"),
            "Expected authentication error for wrong password",
        )

        // 3. Valid email + correct password transitions to OTP challenge; invalid OTP is denied, valid OTP succeeds
        var otpPage = loginBrowser.submitForm(
            loginForm,
            mapOf("username" to email, "password" to password),
        )
        assertEquals(200, otpPage.statusCode, "Expected OTP challenge after valid email and password")
        var otpForm = extractForm(otpPage, "kc-otp-login-form")

        val invalidChallengeOtp = invalidTotpCode(activeSecret, currentTotpStep())
        otpPage = loginBrowser.submitForm(otpForm, mapOf("otp" to invalidChallengeOtp))
        assertEquals(200, otpPage.statusCode, "Invalid TOTP code must deny login")
        otpForm = extractForm(otpPage, "kc-otp-login-form")

        // Use look-ahead step if clock is still in enrollStep so single-use TOTP code rejection is never hit
        val nowStep = currentTotpStep()
        val loginStep = if (nowStep == enrollStep) nowStep + 1 else nowStep
        val validChallengeOtp = generateTotpHmacSha256(activeSecret, loginStep)
        val loginCallbackRes = loginBrowser.submitForm(otpForm, mapOf("otp" to validChallengeOtp))
        val loginTokens = exchangeCallbackForTokens(loginBrowser, loginCallbackRes)
        assertEquals(username, decodeJwtPayload(loginTokens.getString("access_token")).getString("preferred_username"))

        // 4. Existing email with wrong password on a fresh session (single failure after successful login reset)
        val wrongEmailPwBrowser = PkceBrowserSession(baseUrl)
        val wrongEmailPwStart = wrongEmailPwBrowser.get(wrongEmailPwBrowser.authorizationUri())
        assertEquals(200, wrongEmailPwStart.statusCode)
        val wrongEmailPwRes = wrongEmailPwBrowser.submitForm(
            extractForm(wrongEmailPwStart, "kc-form-login"),
            mapOf("username" to email, "password" to "wrong-password-for-email"),
        )
        assertEquals(200, wrongEmailPwRes.statusCode, "Wrong password for existing email must be denied")
        extractForm(wrongEmailPwRes, "kc-form-login")
        assertTrue(
            wrongEmailPwRes.body.contains("aria-invalid=\"true\"") || wrongEmailPwRes.body.contains("input-error"),
            "Expected authentication error for email login with wrong password",
        )
    }

    private fun requestServiceToken(clientId: String, clientSecret: String, scope: String): String {
        val response = postTokenEndpoint(
            form = mapOf(
                "grant_type" to "client_credentials",
                "scope" to scope,
            ),
            basicAuth = "$clientId:$clientSecret",
        )
        assertEquals(200, response.statusCode(), "Token request failed for $clientId: ${response.body()}")
        val body = JsonObject(response.body())
        assertEquals("Bearer", body.getString("token_type"))
        assertFalse(body.containsKey("refresh_token"), "client_credentials must not issue refresh_token")
        return body.getString("access_token")
    }

    private fun postTokenEndpoint(
        form: Map<String, String>,
        basicAuth: String? = null,
    ): HttpResponse<String> {
        val baseUrl = System.getProperty(KeycloakContainerResource.KEYCLOAK_BASE_URL_PROPERTY)
        val builder = HttpRequest.newBuilder(
            URI.create("$baseUrl/realms/${KeycloakContainerResource.REALM}/protocol/openid-connect/token"),
        )
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(HttpRequest.BodyPublishers.ofString(formEncode(form)))
        if (basicAuth != null) {
            val encoded = Base64.getEncoder().encodeToString(basicAuth.toByteArray(StandardCharsets.UTF_8))
            builder.header("Authorization", "Basic $encoded")
        }
        return http.send(builder.build(), HttpResponse.BodyHandlers.ofString())
    }

    private fun authenticateUserViaPkce(username: String, password: String): JsonObject {
        val baseUrl = System.getProperty(KeycloakContainerResource.KEYCLOAK_BASE_URL_PROPERTY)
        val redirectUri = "http://localhost:3000/auth/callback"
        val verifierBytes = ByteArray(48).also { SecureRandom().nextBytes(it) }
        val verifier = Base64.getUrlEncoder().withoutPadding().encodeToString(verifierBytes)
        val challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(StandardCharsets.US_ASCII)),
        )
        val state = UUID.randomUUID().toString()
        val nonce = UUID.randomUUID().toString()

        val authQuery = formEncode(
            mapOf(
                "response_type" to "code",
                "client_id" to "monster-tamer-web",
                "redirect_uri" to redirectUri,
                "scope" to "openid game:read game:write",
                "state" to state,
                "nonce" to nonce,
                "code_challenge" to challenge,
                "code_challenge_method" to "S256",
            ),
        )
        val browserClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .build()

        val loginPageRes = browserClient.send(
            HttpRequest.newBuilder(
                URI.create("$baseUrl/realms/${KeycloakContainerResource.REALM}/protocol/openid-connect/auth?$authQuery"),
            ).GET().build(),
            HttpResponse.BodyHandlers.ofString(),
        )
        assertEquals(200, loginPageRes.statusCode(), "Expected Keycloak login page")
        val cookieHeader = loginPageRes.headers().allValues("set-cookie")
            .map { it.substringBefore(';').trim() }
            .filter(String::isNotBlank)
            .joinToString("; ")
        val actionMatch = FORM_ACTION_REGEX.find(loginPageRes.body())
            ?: error("Could not locate login form action in Keycloak HTML")
        val formAction = actionMatch.groupValues[1].replace("&amp;", "&")

        val submitBuilder = HttpRequest.newBuilder(URI.create(formAction))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(
                HttpRequest.BodyPublishers.ofString(
                    formEncode(mapOf("username" to username, "password" to password)),
                ),
            )
        if (cookieHeader.isNotBlank()) {
            submitBuilder.header("Cookie", cookieHeader)
        }
        val submitRes = browserClient.send(submitBuilder.build(), HttpResponse.BodyHandlers.ofString())
        assertEquals(302, submitRes.statusCode(), "Expected redirect to callback, got ${submitRes.statusCode()}")
        val location = submitRes.headers().firstValue("Location").orElseThrow()
        assertTrue(location.startsWith(redirectUri), "Unexpected redirect URI: $location")

        val queryParams = parseQuery(URI.create(location).rawQuery.orEmpty())
        assertEquals(state, queryParams["state"])
        val code = requireNotNull(queryParams["code"]) { "Authorization code missing from redirect" }

        val tokenRes = postTokenEndpoint(
            form = mapOf(
                "grant_type" to "authorization_code",
                "client_id" to "monster-tamer-web",
                "code" to code,
                "redirect_uri" to redirectUri,
                "code_verifier" to verifier,
            ),
        )
        assertEquals(200, tokenRes.statusCode(), "PKCE token exchange failed: ${tokenRes.body()}")
        val tokens = JsonObject(tokenRes.body())
        val idClaims = decodeJwtPayload(tokens.getString("id_token"))
        assertEquals(nonce, idClaims.getString("nonce"))
        return tokens
    }

    private fun assertServiceClaims(
        token: String,
        expectedClientId: String,
        requiredAudience: String,
        forbiddenAudiences: List<String>,
        requiredScopes: Set<String>,
        forbiddenScopes: Set<String>,
    ) {
        val claims = decodeJwtPayload(token)
        assertEquals(expectedClientId, claims.getString("client_id"))
        assertNotNull(UUID.fromString(claims.getString("sub")))
        val audiences = when (val rawAud = claims.getValue("aud")) {
            is JsonArray -> rawAud.map { it.toString() }.toSet()
            is String -> setOf(rawAud)
            else -> emptySet()
        }
        assertTrue(requiredAudience in audiences, "Expected audience $requiredAudience in $audiences")
        for (forbidden in forbiddenAudiences) {
            assertFalse(forbidden in audiences, "Audience $forbidden must not appear in $audiences")
        }
        val scopes = claims.getString("scope").orEmpty().split(' ').filter(String::isNotBlank).toSet()
        for (req in requiredScopes) {
            assertTrue(req in scopes, "Expected scope $req in $scopes")
        }
        for (forbidden in forbiddenScopes) {
            assertFalse(forbidden in scopes, "Scope $forbidden must not appear in $scopes")
        }
    }

    private fun decodeJwtPayload(jwt: String): JsonObject {
        val payloadPart = jwt.split('.')[1]
        val decoded = String(Base64.getUrlDecoder().decode(payloadPart), StandardCharsets.UTF_8)
        return JsonObject(decoded)
    }

    private fun parseQuery(rawQuery: String): Map<String, String> = rawQuery
        .split('&')
        .filter(String::isNotBlank)
        .associate { entry ->
            val parts = entry.split('=', limit = 2)
            URLDecoder.decode(parts[0], StandardCharsets.UTF_8) to
                if (parts.size == 2) URLDecoder.decode(parts[1], StandardCharsets.UTF_8) else ""
        }

    private fun obtainAdminToken(baseUrl: String): String {
        val request = HttpRequest.newBuilder(URI.create("$baseUrl/realms/master/protocol/openid-connect/token"))
            .header("Content-Type", "application/x-www-form-urlencoded")
            .POST(
                HttpRequest.BodyPublishers.ofString(
                    formEncode(
                        mapOf(
                            "grant_type" to "password",
                            "client_id" to "admin-cli",
                            "username" to KeycloakContainerResource.ADMIN_USERNAME,
                            "password" to KeycloakContainerResource.ADMIN_PASSWORD,
                        ),
                    ),
                ),
            )
            .build()
        val response = http.send(request, HttpResponse.BodyHandlers.ofString())
        assertEquals(200, response.statusCode(), "Admin token request failed: ${response.body()}")
        return JsonObject(response.body()).getString("access_token")
    }

    private fun adminGet(baseUrl: String, adminToken: String, path: String): HttpResponse<String> {
        val request = HttpRequest.newBuilder(
            URI.create("$baseUrl/admin/realms/${KeycloakContainerResource.REALM}$path"),
        )
            .header("Authorization", "Bearer $adminToken")
            .GET()
            .build()
        return http.send(request, HttpResponse.BodyHandlers.ofString())
    }

    private fun findUsersByUsername(baseUrl: String, adminToken: String, username: String): JsonArray {
        val res = adminGet(baseUrl, adminToken, "/users?username=${urlEncode(username)}&exact=true")
        assertEquals(200, res.statusCode(), res.body())
        return JsonArray(res.body())
    }

    private fun findUsersByEmail(baseUrl: String, adminToken: String, email: String): JsonArray {
        val res = adminGet(baseUrl, adminToken, "/users?email=${urlEncode(email)}&exact=true")
        assertEquals(200, res.statusCode(), res.body())
        return JsonArray(res.body())
    }

    private fun openRegistrationPage(browser: PkceBrowserSession): BrowserResponse {
        val loginPage = browser.get(browser.authorizationUri())
        assertEquals(200, loginPage.statusCode, "Expected Keycloak login page")
        val registrationHref = ANCHOR_HREF_REGEX.findAll(loginPage.body)
            .map { unescapeHtml(it.groupValues[1]) }
            .firstOrNull { it.contains("registration") }
            ?: error("Could not locate registration link on Keycloak login page")
        val registrationPage = browser.get(loginPage.uri.resolve(registrationHref))
        assertEquals(
            200,
            registrationPage.statusCode,
            "Expected Keycloak registration page, got ${registrationPage.statusCode}: ${registrationPage.body.take(400)}",
        )
        return registrationPage
    }

    private fun exchangeCallbackForTokens(
        browser: PkceBrowserSession,
        callbackResponse: BrowserResponse,
    ): JsonObject {
        assertEquals(
            302,
            callbackResponse.statusCode,
            "Expected 302 redirect to callback, got ${callbackResponse.statusCode}",
        )
        val location = requireNotNull(callbackResponse.location) { "Callback Location header missing" }
        assertTrue(location.startsWith(browser.redirectUri), "Unexpected redirect URI: $location")
        val queryParams = parseQuery(URI.create(location).rawQuery.orEmpty())
        assertEquals(browser.state, queryParams["state"])
        val code = requireNotNull(queryParams["code"]) { "Authorization code missing from callback redirect" }

        val tokenRes = postTokenEndpoint(
            form = mapOf(
                "grant_type" to "authorization_code",
                "client_id" to "monster-tamer-web",
                "code" to code,
                "redirect_uri" to browser.redirectUri,
                "code_verifier" to browser.verifier,
            ),
        )
        assertEquals(200, tokenRes.statusCode(), "PKCE token exchange failed: ${tokenRes.body()}")
        val tokens = JsonObject(tokenRes.body())
        val idClaims = decodeJwtPayload(tokens.getString("id_token"))
        assertEquals(browser.nonce, idClaims.getString("nonce"))
        return tokens
    }

    private fun extractForm(page: BrowserResponse, formId: String): HtmlForm {
        val match = FORM_BLOCK_REGEX.findAll(page.body).firstOrNull { candidate ->
            ID_ATTR_REGEX.find(candidate.groupValues[1])?.groupValues?.get(1) == formId
        } ?: error("Could not locate form id='$formId' in Keycloak HTML")

        val actionAttr = ACTION_ATTR_REGEX.find(match.groupValues[1])?.groupValues?.get(1)
            ?: error("Form '$formId' has no action attribute")
        val actionUri = page.uri.resolve(unescapeHtml(actionAttr))

        val inputNames = linkedSetOf<String>()
        val hiddenFields = linkedMapOf<String, String>()
        for (input in INPUT_TAG_REGEX.findAll(match.groupValues[2])) {
            val attrs = input.groupValues[1]
            val name = NAME_ATTR_REGEX.find(attrs)?.groupValues?.get(1) ?: continue
            inputNames.add(name)
            val type = TYPE_ATTR_REGEX.find(attrs)?.groupValues?.get(1)?.lowercase()
            if (type == "hidden") {
                val value = VALUE_ATTR_REGEX.find(attrs)?.groupValues?.get(1)?.let(::unescapeHtml).orEmpty()
                hiddenFields[name] = value
            }
        }
        return HtmlForm(actionUri = actionUri, inputNames = inputNames, hiddenFields = hiddenFields)
    }

    private fun currentTotpStep(): Long = Instant.now().epochSecond / TOTP_PERIOD_SECONDS

    private fun generateTotpHmacSha256(rawSecret: String, timeStep: Long): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(rawSecret.toByteArray(StandardCharsets.UTF_8), "HmacSHA256"))
        val hash = mac.doFinal(ByteBuffer.allocate(Long.SIZE_BYTES).putLong(timeStep).array())
        val offset = hash[hash.size - 1].toInt() and 0x0f
        val binary = ((hash[offset].toInt() and 0x7f) shl 24) or
            ((hash[offset + 1].toInt() and 0xff) shl 16) or
            ((hash[offset + 2].toInt() and 0xff) shl 8) or
            (hash[offset + 3].toInt() and 0xff)
        return (binary % TOTP_MODULO).toString().padStart(TOTP_DIGITS, '0')
    }

    private fun invalidTotpCode(rawSecret: String, baseStep: Long): String {
        val validWindow = (-1L..1L).map { generateTotpHmacSha256(rawSecret, baseStep + it) }.toSet()
        var candidate = 111111
        while (candidate.toString().padStart(TOTP_DIGITS, '0') in validWindow) {
            candidate = (candidate + 137) % TOTP_MODULO
        }
        return candidate.toString().padStart(TOTP_DIGITS, '0')
    }

    private fun unescapeHtml(value: String): String = value
        .replace("&amp;", "&")
        .replace("&quot;", "\"")
        .replace("&#39;", "'")
        .replace("&lt;", "<")
        .replace("&gt;", ">")

    private data class BrowserResponse(
        val statusCode: Int,
        val uri: URI,
        val location: String?,
        val body: String,
    )

    private data class HtmlForm(
        val actionUri: URI,
        val inputNames: Set<String>,
        val hiddenFields: Map<String, String>,
    )

    private class PkceBrowserSession(
        private val baseUrl: String,
        val redirectUri: String = "http://localhost:3000/auth/callback",
    ) {
        val verifier: String = Base64.getUrlEncoder().withoutPadding().encodeToString(
            ByteArray(48).also { SecureRandom().nextBytes(it) },
        )
        val state: String = UUID.randomUUID().toString()
        val nonce: String = UUID.randomUUID().toString()
        private val cookies = linkedMapOf<String, String>()
        private val client: HttpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.NEVER)
            .build()

        fun authorizationUri(): URI {
            val challenge = Base64.getUrlEncoder().withoutPadding().encodeToString(
                MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(StandardCharsets.US_ASCII)),
            )
            val query = formEncode(
                mapOf(
                    "response_type" to "code",
                    "client_id" to "monster-tamer-web",
                    "redirect_uri" to redirectUri,
                    "scope" to "openid game:read game:write",
                    "state" to state,
                    "nonce" to nonce,
                    "code_challenge" to challenge,
                    "code_challenge_method" to "S256",
                ),
            )
            return URI.create("$baseUrl/realms/${KeycloakContainerResource.REALM}/protocol/openid-connect/auth?$query")
        }

        fun get(uri: URI): BrowserResponse = follow(uri) { target ->
            withCookies(HttpRequest.newBuilder(target)).GET().build()
        }

        fun submitForm(form: HtmlForm, overrides: Map<String, String>): BrowserResponse {
            val payload = LinkedHashMap<String, String>(form.hiddenFields)
            payload.putAll(overrides)
            return follow(form.actionUri) { target ->
                withCookies(HttpRequest.newBuilder(target))
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(formEncode(payload)))
                    .build()
            }
        }

        private fun withCookies(builder: HttpRequest.Builder): HttpRequest.Builder {
            if (cookies.isNotEmpty()) {
                builder.header("Cookie", cookies.entries.joinToString("; ") { (k, v) -> "$k=$v" })
            }
            return builder
        }

        private fun captureCookies(response: HttpResponse<String>) {
            for (setCookie in response.headers().allValues("set-cookie")) {
                val pair = setCookie.substringBefore(';').trim()
                val eq = pair.indexOf('=')
                if (eq <= 0) {
                    continue
                }
                val name = pair.substring(0, eq).trim()
                val value = pair.substring(eq + 1).trim()
                if (value.isEmpty() || setCookie.contains("Max-Age=0", ignoreCase = true)) {
                    cookies.remove(name)
                } else {
                    cookies[name] = value
                }
            }
        }

        private fun follow(initialUri: URI, requestBuilder: (URI) -> HttpRequest): BrowserResponse {
            var currentUri = initialUri
            var response = client.send(requestBuilder(currentUri), HttpResponse.BodyHandlers.ofString())
            captureCookies(response)
            repeat(MAX_REDIRECTS) {
                val location = response.headers().firstValue("Location").orElse(null)
                if (response.statusCode() !in 300..399 || location.isNullOrBlank()) {
                    return BrowserResponse(response.statusCode(), currentUri, location, response.body())
                }
                if (location.startsWith(redirectUri)) {
                    return BrowserResponse(response.statusCode(), currentUri, location, response.body())
                }
                currentUri = currentUri.resolve(location)
                response = client.send(
                    withCookies(HttpRequest.newBuilder(currentUri)).GET().build(),
                    HttpResponse.BodyHandlers.ofString(),
                )
                captureCookies(response)
            }
            error("Keycloak returned too many redirects starting from $initialUri")
        }
    }

    companion object {
        private val FORM_ACTION_REGEX = Regex("""<form[^>]*\baction="([^"]+)"""")
        private val FORM_BLOCK_REGEX = Regex(
            """<form\b([^>]*)>(.*?)</form>""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.IGNORE_CASE),
        )
        private val INPUT_TAG_REGEX = Regex("""<input\b([^>]*)/?>""", RegexOption.IGNORE_CASE)
        private val ID_ATTR_REGEX = Regex("""\bid="([^"]+)"""")
        private val ACTION_ATTR_REGEX = Regex("""\baction="([^"]+)"""")
        private val NAME_ATTR_REGEX = Regex("""\bname="([^"]+)"""")
        private val TYPE_ATTR_REGEX = Regex("""\btype="([^"]+)"""")
        private val VALUE_ATTR_REGEX = Regex("""\bvalue="([^"]*)"""")
        private val ANCHOR_HREF_REGEX = Regex("""<a\b[^>]*\bhref="([^"]+)"""", RegexOption.IGNORE_CASE)
        private const val MAX_REDIRECTS = 12
        private const val TOTP_PERIOD_SECONDS = 30L
        private const val TOTP_DIGITS = 6
        private const val TOTP_MODULO = 1_000_000
    }
}

private fun urlEncode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8)

private fun formEncode(values: Map<String, String>): String = values.entries.joinToString("&") { (k, v) ->
    "${urlEncode(k)}=${urlEncode(v)}"
}
