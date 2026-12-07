package it.uni.monstertamer.iam

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import io.quarkus.test.junit.QuarkusTest
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import io.restassured.response.Response
import it.uni.monstertamer.iam.adapter.inbound.rest.AuthResource
import it.uni.monstertamer.iam.application.port.outbound.AccountRepository
import it.uni.monstertamer.iam.application.port.outbound.AuthenticationSessionRepository
import it.uni.monstertamer.iam.application.port.outbound.TokenDigest
import it.uni.monstertamer.iam.domain.model.Username
import jakarta.inject.Inject
import jakarta.persistence.EntityManager
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.nullValue
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigInteger
import java.net.URI
import java.net.URLDecoder
import java.security.KeyFactory
import java.security.MessageDigest
import java.security.Signature
import java.security.spec.RSAPublicKeySpec
import java.util.Base64
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors

@QuarkusTest
class IamApiTest {
    @Inject
    lateinit var accountRepository: AccountRepository

    @Inject
    lateinit var sessionRepository: AuthenticationSessionRepository

    @Inject
    lateinit var tokenDigest: TokenDigest

    @Inject
    lateinit var entityManager: EntityManager

    private val objectMapper = ObjectMapper()

    @Test
    fun `registration validates input enforces normalized uniqueness and hashes passwords`() {
        val username = "player-${uniqueSuffix()}"
        val response = register(username)
        response.then().statusCode(201).body("username", equalTo(username)).body("passwordHash", nullValue())

        register(username.uppercase()).then().statusCode(409)
            .contentType("application/problem+json")
            .body("code", equalTo("USERNAME_ALREADY_EXISTS"))

        val saved = accountRepository.findByUsername(Username.parse(username))!!
        assertTrue(saved.passwordHash.startsWith("$2"))
        assertTrue(saved.passwordHash != PASSWORD)

        given().contentType(ContentType.JSON).body("""{"username":"ab","password":"short"}""")
            .header("X-Correlation-ID", "registration-validation")
            .`when`().post("/api/v1/auth/register")
            .then().statusCode(400)
            .body("code", equalTo("VALIDATION_FAILED"))
            .body("correlationId", equalTo("registration-validation"))
            .header("X-Correlation-ID", "registration-validation")
    }

    @Test
    fun `concurrent registration creates only one normalized account`() {
        val username = "race-${uniqueSuffix()}"
        val executor = Executors.newFixedThreadPool(2)
        try {
            val responses = listOf(username, username.uppercase()).map {
                executor.submit(Callable { register(it) })
            }.map { it.get() }
            assertEquals(listOf(201, 409), responses.map { it.statusCode }.sorted())
            assertEquals(1, responses.count { it.statusCode == 201 })
        } finally {
            executor.shutdownNow()
        }
    }

    @Test
    fun `login creates a secure session and hides credential failure details`() {
        val username = "login-${uniqueSuffix()}"
        register(username)
        val login = login(username)
        login.then().statusCode(204).header("Set-Cookie", containsString("HttpOnly"))
            .header("Set-Cookie", containsString("Secure"))
            .header("Set-Cookie", containsString("SameSite=Lax"))
        val session = login.cookie(AuthResource.SESSION_COOKIE)
        assertNotNull(sessionRepository.findByTokenHash(tokenDigest.digest(session)))

        val wrongPassword = login(username, "wrong-password")
        val unknownUser = login("missing-${uniqueSuffix()}", PASSWORD)
        wrongPassword.then().statusCode(401).body("code", equalTo("INVALID_CREDENTIALS"))
        unknownUser.then().statusCode(401).body("code", equalTo("INVALID_CREDENTIALS"))
        assertEquals(
            wrongPassword.jsonPath().getString("detail"),
            unknownUser.jsonPath().getString("detail"),
        )
    }

    @Test
    fun `logout revokes the session and refresh family and expires the cookie`() {
        val username = "logout-${uniqueSuffix()}"
        register(username)
        val session = login(username).cookie(AuthResource.SESSION_COOKIE)
        val verifier = "g".repeat(43)
        val authorization = authorize(session, verifier)
        val refreshToken = exchange(authorization.code, verifier).jsonPath().getString("refresh_token")

        logout(session, refreshToken).then().statusCode(204)
            .header("Cache-Control", "no-store")
            .header("Set-Cookie", containsString("Max-Age=0"))
            .header("Set-Cookie", containsString("HttpOnly"))
            .header("Set-Cookie", containsString("Secure"))

        assertNotNull(sessionRepository.findByTokenHash(tokenDigest.digest(session))?.revokedAt)
        authorizeParameters(challenge(verifier))
            .cookie(AuthResource.SESSION_COOKIE, session)
            .`when`().get("/oauth2/authorize")
            .then().statusCode(302)
            .header("Location", containsString("error=login_required"))
            .header("Cache-Control", equalTo("no-store"))
        refresh(refreshToken, null).then().statusCode(400).body("error", equalTo("invalid_grant"))

        logout(session, refreshToken).then().statusCode(204)
        logout(null, null).then().statusCode(204)
    }

    @Test
    fun `authorization code pkce jwt jwks and refresh rotation work end to end`() {
        val username = "oauth-${uniqueSuffix()}"
        val accountId = register(username).jsonPath().getString("id")
        val session = login(username).cookie(AuthResource.SESSION_COOKIE)
        val verifier = "a".repeat(43)
        val authorization = authorize(session, verifier)
        assertEquals("test-state-${session.take(8)}", authorization.state)

        val tokenResponse = exchange(authorization.code, verifier)
        tokenResponse.then().statusCode(200)
            .header("Cache-Control", "no-store")
            .header("Pragma", "no-cache")
            .body("token_type", equalTo("Bearer"))
            .body("scope", equalTo("game:read game:write"))
            .body("expires_in", equalTo(900))
        val accessToken = tokenResponse.jsonPath().getString("access_token")
        val refreshToken = tokenResponse.jsonPath().getString("refresh_token")
        verifyAccessToken(accessToken, accountId, "game:read game:write")

        assertNotNull(
            entityManager.createNativeQuery("SELECT consumed_at FROM iam.authorization_codes WHERE code_hash = :hash")
                .setParameter("hash", tokenDigest.digest(authorization.code))
                .singleResult,
        )
        assertNotNull(
            entityManager.createNativeQuery("SELECT id FROM iam.refresh_tokens WHERE token_hash = :hash")
                .setParameter("hash", tokenDigest.digest(refreshToken))
                .singleResult,
        )

        val refreshed = refresh(refreshToken, "game:read")
        refreshed.then().statusCode(200).body("scope", equalTo("game:read"))
        verifyAccessToken(refreshed.jsonPath().getString("access_token"), accountId, "game:read")

        refresh(refreshToken, null).then().statusCode(400).body("error", equalTo("invalid_grant"))
        refresh(refreshed.jsonPath().getString("refresh_token"), null)
            .then().statusCode(400).body("error", equalTo("invalid_grant"))
        exchange(authorization.code, verifier).then().statusCode(400).body("error", equalTo("invalid_grant"))
    }

    @Test
    fun `invalid pkce consumes a code and unsafe authorization requests are rejected`() {
        val username = "pkce-${uniqueSuffix()}"
        register(username)
        val session = login(username).cookie(AuthResource.SESSION_COOKIE)
        val authorization = authorize(session, "b".repeat(43))
        exchange(authorization.code, "c".repeat(43)).then().statusCode(400).body("error", equalTo("invalid_grant"))
        exchange(authorization.code, "b".repeat(43)).then().statusCode(400).body("error", equalTo("invalid_grant"))

        given().queryParam("client_id", CLIENT_ID)
            .queryParam("redirect_uri", "https://attacker.test/callback")
            .`when`().get("/oauth2/authorize")
            .then().statusCode(400).header("Location", nullValue())

        authorizeParameters("d".repeat(43), method = "plain")
            .`when`().get("/oauth2/authorize")
            .then().statusCode(302)
            .header("Location", containsString("error=invalid_request"))

        authorizeParameters("e".repeat(43))
            .`when`().get("/oauth2/authorize")
            .then().statusCode(302)
            .header("Location", containsString("error=login_required"))
            .header("Cache-Control", equalTo("no-store"))

        authorizeParameters("f".repeat(43), scope = "admin:write")
            .cookie(AuthResource.SESSION_COOKIE, session)
            .`when`().get("/oauth2/authorize")
            .then().statusCode(302)
            .header("Location", containsString("error=invalid_scope"))
    }

    @Test
    fun `oauth metadata jwks token errors and openapi are exposed`() {
        given().`when`().get("/.well-known/oauth-authorization-server")
            .then().statusCode(200)
            .body("issuer", equalTo("https://iam.test"))
            .body("token_endpoint", equalTo("https://iam.test/oauth2/token"))
            .body("code_challenge_methods_supported[0]", equalTo("S256"))

        given().`when`().get("/.well-known/jwks.json")
            .then().statusCode(200)
            .body("keys[0].kty", equalTo("RSA"))
            .body("keys[0].alg", equalTo("RS256"))
            .body("keys[0].d", nullValue())

        given().contentType(ContentType.URLENC).formParam("grant_type", "password")
            .`when`().post("/oauth2/token")
            .then().statusCode(400).body("error", equalTo("unsupported_grant_type"))
            .header("Cache-Control", "no-store")

        given().`when`().get("/q/openapi")
            .then().statusCode(200).body(containsString("/oauth2/token"))

        given().`when`().get("/api/v1/not-found")
            .then().statusCode(404).contentType("application/problem+json")
            .body("code", equalTo("RESOURCE_NOT_FOUND"))
    }

    private fun uniqueSuffix(): String = UUID.randomUUID().toString().replace("-", "").take(16)

    private fun register(username: String, password: String = PASSWORD): Response = given()
        .contentType(ContentType.JSON)
        .body("""{"username":"$username","password":"$password"}""")
        .`when`().post("/api/v1/auth/register")

    private fun login(username: String, password: String = PASSWORD): Response = given()
        .contentType(ContentType.JSON)
        .body("""{"username":"$username","password":"$password"}""")
        .`when`().post("/api/v1/auth/login")

    private fun logout(session: String?, refreshToken: String?): Response {
        val request = given().contentType(ContentType.JSON)
        session?.let { request.cookie(AuthResource.SESSION_COOKIE, it) }
        request.body(if (refreshToken == null) "{}" else """{"refresh_token":"$refreshToken"}""")
        return request.`when`().post("/api/v1/auth/logout")
    }

    private fun authorize(session: String, verifier: String): Authorization {
        val response = authorizeParameters(challenge(verifier), state = "test-state-${session.take(8)}")
            .cookie(AuthResource.SESSION_COOKIE, session)
            .`when`().get("/oauth2/authorize")
        response.then().statusCode(302)
        val parameters = queryParameters(response.header("Location"))
        return Authorization(parameters.getValue("code"), parameters.getValue("state"))
    }

    private fun authorizeParameters(
        challenge: String,
        method: String = "S256",
        state: String = "fixed-test-state",
        scope: String = "game:read game:write",
    ) = given()
        .redirects().follow(false)
        .queryParam("response_type", "code")
        .queryParam("client_id", CLIENT_ID)
        .queryParam("redirect_uri", REDIRECT_URI)
        .queryParam("scope", scope)
        .queryParam("code_challenge", challenge)
        .queryParam("code_challenge_method", method)
        .queryParam("state", state)

    private fun exchange(code: String, verifier: String): Response = given()
        .contentType(ContentType.URLENC)
        .formParam("grant_type", "authorization_code")
        .formParam("client_id", CLIENT_ID)
        .formParam("code", code)
        .formParam("redirect_uri", REDIRECT_URI)
        .formParam("code_verifier", verifier)
        .`when`().post("/oauth2/token")

    private fun refresh(token: String, scope: String?): Response {
        val request = given()
            .contentType(ContentType.URLENC)
            .formParam("grant_type", "refresh_token")
            .formParam("client_id", CLIENT_ID)
            .formParam("refresh_token", token)
        scope?.let { request.formParam("scope", it) }
        return request.`when`().post("/oauth2/token")
    }

    private fun verifyAccessToken(token: String, accountId: String, expectedScope: String) {
        val parts = token.split('.')
        assertEquals(3, parts.size)
        val header = json(parts[0])
        val claims = json(parts[1])
        assertEquals("RS256", header["alg"].asText())
        assertEquals("at+jwt", header["typ"].asText())
        assertEquals("https://iam.test", claims["iss"].asText())
        assertEquals(accountId, claims["sub"].asText())
        val audience = claims["aud"]
        assertEquals("monster-tamer-api", if (audience.isArray) audience[0].asText() else audience.asText())
        assertEquals(CLIENT_ID, claims["client_id"].asText())
        assertEquals(expectedScope, claims["scope"].asText())
        assertTrue(claims.has("jti"))
        assertTrue(claims["exp"].asLong() > claims["iat"].asLong())
        assertTrue(claims.has("nbf"))

        val jwks = given().`when`().get("/.well-known/jwks.json").jsonPath().getMap<String, String>("keys[0]")
        assertEquals(header["kid"].asText(), jwks.getValue("kid"))
        val publicKey = KeyFactory.getInstance("RSA").generatePublic(
            RSAPublicKeySpec(
                BigInteger(1, Base64.getUrlDecoder().decode(jwks.getValue("n"))),
                BigInteger(1, Base64.getUrlDecoder().decode(jwks.getValue("e"))),
            ),
        )
        val verifier = Signature.getInstance("SHA256withRSA").apply { initVerify(publicKey) }
        verifier.update("${parts[0]}.${parts[1]}".toByteArray(Charsets.US_ASCII))
        assertTrue(verifier.verify(Base64.getUrlDecoder().decode(parts[2])))
    }

    private fun json(value: String): JsonNode = objectMapper.readTree(Base64.getUrlDecoder().decode(value))

    private fun challenge(verifier: String): String = Base64.getUrlEncoder().withoutPadding()
        .encodeToString(MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)))

    private fun queryParameters(location: String): Map<String, String> = URI.create(location).rawQuery.split('&').associate {
        val parts = it.split('=', limit = 2)
        URLDecoder.decode(parts[0], Charsets.UTF_8) to URLDecoder.decode(parts[1], Charsets.UTF_8)
    }

    private data class Authorization(val code: String, val state: String)

    companion object {
        private const val PASSWORD = "correct-horse"
        private const val CLIENT_ID = "monster-tamer-web"
        private const val REDIRECT_URI = "http://localhost:3000/auth/callback"
    }
}
