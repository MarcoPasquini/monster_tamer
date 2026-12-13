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
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths
import java.security.MessageDigest
import java.security.SecureRandom
import java.time.Duration
import java.util.Base64
import java.util.UUID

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

        val keycloak = GenericContainer("quay.io/keycloak/keycloak:26.8.2")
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
        const val TEST_USERNAME = "ash_ketchum"
        const val TEST_USER_PASSWORD = "correct-horse-battery-staple"
        private const val ADMIN_USERNAME = "admin"
        private const val ADMIN_PASSWORD = "it-admin-password"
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

        // Enforce @RequireServiceClient across all 3 internal target endpoints against live Keycloak JWKS
        given().header("Authorization", "Bearer $collectionToken")
            .`when`().get("/test/internal/catalog").then().statusCode(200).body(equalTo("collection-team"))
        given().header("Authorization", "Bearer $collectionToken")
            .`when`().get("/test/internal/collection-write").then().statusCode(403)
        given().header("Authorization", "Bearer $collectionToken")
            .`when`().get("/test/internal/economy").then().statusCode(403)
        given().header("Authorization", "Bearer $collectionToken")
            .`when`().get("/test/game").then().statusCode(403)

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
            .`when`().get("/test/internal/economy").then().statusCode(403)

        given().header("Authorization", "Bearer $profileEconomyToken")
            .`when`().get("/test/internal/economy").then().statusCode(200).body(equalTo("player-profile"))
        given().header("Authorization", "Bearer $profileEconomyToken")
            .`when`().get("/test/internal/collection-write").then().statusCode(403)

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

    companion object {
        private val FORM_ACTION_REGEX = Regex("""<form[^>]*\baction="([^"]+)"""")
    }
}

private fun urlEncode(value: String): String = URLEncoder.encode(value, StandardCharsets.UTF_8)

private fun formEncode(values: Map<String, String>): String = values.entries.joinToString("&") { (k, v) ->
    "${urlEncode(k)}=${urlEncode(v)}"
}
