package it.uni.monstertamer.iam

import com.fasterxml.jackson.databind.JsonNode
import com.fasterxml.jackson.databind.ObjectMapper
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import io.restassured.response.Response
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.hasItem
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.math.BigInteger
import java.security.KeyFactory
import java.security.Signature
import java.security.spec.RSAPublicKeySpec
import java.util.Base64

@QuarkusTest
@TestProfile(ServiceClientTestProfile::class)
class ServiceClientApiTest {
    private val objectMapper = ObjectMapper()

    @Test
    fun `client credentials issue an audience restricted service jwt without a refresh token`() {
        val response = serviceToken(scope = "encounter-consequences:apply")
        response.then().statusCode(200)
            .header("Cache-Control", "no-store")
            .header("Pragma", "no-cache")
            .body("token_type", equalTo("Bearer"))
            .body("expires_in", equalTo(300))
            .body("scope", equalTo("encounter-consequences:apply"))

        val body = response.jsonPath().getMap<String, Any>("")
        assertFalse(body.containsKey("refresh_token"))
        val token = body.getValue("access_token").toString()
        val parts = token.split('.')
        assertEquals(3, parts.size)
        val header = json(parts[0])
        val claims = json(parts[1])
        assertEquals("RS256", header["alg"].asText())
        assertEquals("at+jwt", header["typ"].asText())
        assertEquals("https://iam.test", claims["iss"].asText())
        assertEquals(SERVICE_CLIENT, claims["sub"].asText())
        assertEquals(SERVICE_CLIENT, claims["client_id"].asText())
        val audience = claims["aud"]
        assertEquals("collection-team-internal", if (audience.isArray) audience[0].asText() else audience.asText())
        assertEquals("encounter-consequences:apply", claims["scope"].asText())
        assertEquals(300, claims["exp"].asLong() - claims["iat"].asLong())
        assertTrue(claims.has("jti"))
        assertTrue(claims.has("nbf"))
        verifySignature(parts, header["kid"].asText())
    }

    @Test
    fun `omitted scope uses only the clients registered scopes`() {
        val scopes = serviceToken().then().statusCode(200)
            .extract().path<String>("scope")
            .split(" ")
        val registeredScopes = setOf(
            "collection:read",
            "collection:write",
            "encounter-consequences:apply",
            "roster:read",
        )

        assertEquals(registeredScopes, scopes.toSet())
        assertEquals(scopes.size, scopes.toSet().size)
    }

    @Test
    fun `invalid service credentials and excessive scopes are rejected`() {
        listOf(
            serviceToken(secret = "wrong-secret"),
            serviceToken(clientId = "unknown-service"),
            serviceToken(clientId = "monster-tamer-web"),
            given().contentType(ContentType.URLENC).formParam("grant_type", "client_credentials")
                .`when`().post("/oauth2/token"),
            given().contentType(ContentType.URLENC).formParam("grant_type", "client_credentials")
                .header("Authorization", "Basic not-valid-base64")
                .`when`().post("/oauth2/token"),
        ).forEach {
            it.then().statusCode(401)
                .body("error", equalTo("invalid_client"))
                .header("WWW-Authenticate", containsString("Basic"))
                .header("Cache-Control", "no-store")
        }

        serviceToken(scope = "game:write").then().statusCode(400)
            .body("error", equalTo("invalid_scope"))
        serviceToken(scope = "").then().statusCode(400)
            .body("error", equalTo("invalid_scope"))
    }

    @Test
    fun `metadata advertises client credentials and registered service scopes`() {
        given().`when`().get("/.well-known/oauth-authorization-server")
            .then().statusCode(200)
            .body("grant_types_supported", hasItem("client_credentials"))
            .body("token_endpoint_auth_methods_supported", hasItem("client_secret_basic"))
            .body("scopes_supported", hasItem("encounter-consequences:apply"))
            .body("scopes_supported", hasItem("roster:read"))
            .body("scopes_supported", hasItem("collection:read"))
            .body("scopes_supported", hasItem("collection:write"))
    }

    private fun serviceToken(
        clientId: String = SERVICE_CLIENT,
        secret: String = ServiceClientTestProfile.TEST_SECRET,
        scope: String? = null,
    ): Response {
        val request = given()
            .auth().preemptive().basic(clientId, secret)
            .contentType(ContentType.URLENC)
            .formParam("grant_type", "client_credentials")
        scope?.let { request.formParam("scope", it) }
        return request.`when`().post("/oauth2/token")
    }

    private fun json(value: String): JsonNode = objectMapper.readTree(Base64.getUrlDecoder().decode(value))

    private fun verifySignature(parts: List<String>, keyId: String) {
        val jwks = given().`when`().get("/.well-known/jwks.json").jsonPath().getMap<String, String>("keys[0]")
        assertEquals(keyId, jwks.getValue("kid"))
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

    companion object {
        private const val SERVICE_CLIENT = "economy-progression"
    }
}
