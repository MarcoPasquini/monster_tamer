package it.uni.monstertamer.iam

import io.quarkus.elytron.security.common.BcryptUtil
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.QuarkusTestProfile
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import jakarta.inject.Inject
import jakarta.persistence.EntityManager
import jakarta.transaction.Transactional
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.not
import org.hamcrest.Matchers.containsString
import org.junit.jupiter.api.Test
import java.util.UUID

class InternalAccountTestProfile : QuarkusTestProfile {
    override fun getConfigOverrides(): Map<String, String> = mapOf(
        "iam.service-clients.clients.player-profile-iam.secret-hash" to BcryptUtil.bcryptHash(PROFILE_SECRET),
        "iam.service-clients.clients.player-profile-iam.audience" to "iam-internal",
        "iam.service-clients.clients.player-profile-iam.scopes" to "iam:read,iam:other",
        "iam.service-clients.clients.unlisted-iam-client.secret-hash" to BcryptUtil.bcryptHash(UNLISTED_SECRET),
        "iam.service-clients.clients.unlisted-iam-client.audience" to "iam-internal",
        "iam.service-clients.clients.unlisted-iam-client.scopes" to "iam:read",
        "iam.service-clients.clients.economy-progression.secret-hash" to BcryptUtil.bcryptHash(OTHER_AUDIENCE_SECRET),
        "iam.service-clients.clients.economy-progression.audience" to "collection-team-internal",
        "iam.service-clients.clients.economy-progression.scopes" to "collection:read",
    )

    companion object {
        const val PROFILE_SECRET = "test-only-profile-iam-secret"
        const val UNLISTED_SECRET = "test-only-unlisted-iam-secret"
        const val OTHER_AUDIENCE_SECRET = "test-only-other-audience-secret"
    }
}

@QuarkusTest
@TestProfile(InternalAccountTestProfile::class)
class InternalAccountApiTest {
    @Inject
    lateinit var entityManager: EntityManager

    @Test
    fun `searches active accounts with exact totalCount, escapes wildcards, and resolves accounts by id`() {
        val prefix = "srch_${UUID.randomUUID().toString().take(6)}"
        val excludedId = registerAccount("${prefix}_me")
        val exactId = registerAccount(prefix)
        val aId = registerAccount("${prefix}_alpha")
        val bId = registerAccount("${prefix}_beta")
        val cId = registerAccount("${prefix}_gamma")
        val disabledId = registerAccount("${prefix}_disabled")
        disableAccount(disabledId)

        val token = serviceToken(
            clientId = "player-profile-iam",
            secret = InternalAccountTestProfile.PROFILE_SECRET,
            scope = "iam:read",
        )

        val response = given()
            .header("Authorization", "Bearer $token")
            .queryParam("query", prefix.uppercase())
            .queryParam("excludeAccountId", excludedId)
            .queryParam("limit", 2)
            .`when`().get("/internal/v1/accounts/search")
            .then()
            .statusCode(200)
            .body("accounts", hasSize<Any>(2))
            .body("totalCount", equalTo(4))
            .body("accounts.username", contains(prefix, "${prefix}_alpha"))
            .extract().asString()

        // Ensure password hash is never exposed
        org.hamcrest.MatcherAssert.assertThat(response, not(containsString("password")))

        // Escaped wildcard search does not match arbitrary usernames
        given()
            .header("Authorization", "Bearer $token")
            .queryParam("query", "%%")
            .`when`().get("/internal/v1/accounts/search")
            .then()
            .statusCode(200)
            .body("accounts", hasSize<Any>(0))
            .body("totalCount", equalTo(0))

        // Get active account by id
        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/internal/v1/accounts/$exactId")
            .then()
            .statusCode(200)
            .body("id", equalTo(exactId))
            .body("username", equalTo(prefix))

        // Disabled or unknown account -> 404
        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/internal/v1/accounts/$disabledId")
            .then()
            .statusCode(404)
            .contentType("application/problem+json")
            .body("code", equalTo("ACCOUNT_NOT_FOUND"))

        // Batch lookup resolves only active accounts
        given()
            .header("Authorization", "Bearer $token")
            .contentType(ContentType.JSON)
            .body(mapOf("accountIds" to listOf(aId, bId, cId, disabledId, UUID.randomUUID().toString())))
            .`when`().post("/internal/v1/accounts/lookup")
            .then()
            .statusCode(200)
            .body("accounts", hasSize<Any>(3))
    }

    @Test
    fun `enforces service client authentication, audience, scope, and validation`() {
        val accountId = registerAccount("sec_${UUID.randomUUID().toString().take(8)}")
        val wrongScopeToken = serviceToken(
            clientId = "player-profile-iam",
            secret = InternalAccountTestProfile.PROFILE_SECRET,
            scope = "iam:other",
        )
        val unlistedClientToken = serviceToken(
            clientId = "unlisted-iam-client",
            secret = InternalAccountTestProfile.UNLISTED_SECRET,
            scope = "iam:read",
        )
        val wrongAudienceToken = serviceToken(
            clientId = "economy-progression",
            secret = InternalAccountTestProfile.OTHER_AUDIENCE_SECRET,
            scope = "collection:read",
        )
        val validToken = serviceToken(
            clientId = "player-profile-iam",
            secret = InternalAccountTestProfile.PROFILE_SECRET,
            scope = "iam:read",
        )

        given().`when`().get("/internal/v1/accounts/$accountId").then().statusCode(401)

        given()
            .header("Authorization", "Bearer $wrongAudienceToken")
            .`when`().get("/internal/v1/accounts/$accountId")
            .then()
            .statusCode(401)

        given()
            .header("Authorization", "Bearer $wrongScopeToken")
            .`when`().get("/internal/v1/accounts/$accountId")
            .then()
            .statusCode(403)
            .contentType("application/problem+json")
            .body("code", equalTo("FORBIDDEN"))

        given()
            .header("Authorization", "Bearer $unlistedClientToken")
            .`when`().get("/internal/v1/accounts/$accountId")
            .then()
            .statusCode(403)
            .contentType("application/problem+json")
            .body("code", equalTo("FORBIDDEN"))

        given()
            .header("Authorization", "Bearer $validToken")
            .`when`().get("/internal/v1/accounts/not-a-uuid")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .body("code", equalTo("VALIDATION_FAILED"))
    }

    private fun registerAccount(username: String): String = given()
        .contentType(ContentType.JSON)
        .body(mapOf("username" to username, "password" to "correct-horse-battery"))
        .`when`().post("/api/v1/auth/register")
        .then()
        .statusCode(201)
        .extract().path("id")

    @Transactional
    fun disableAccount(accountId: String) {
        entityManager.createNativeQuery("UPDATE iam.accounts SET status = 'DISABLED' WHERE id = :id")
            .setParameter("id", UUID.fromString(accountId))
            .executeUpdate()
    }

    private fun serviceToken(clientId: String, secret: String, scope: String): String = given()
        .auth().preemptive().basic(clientId, secret)
        .contentType(ContentType.URLENC)
        .formParam("grant_type", "client_credentials")
        .formParam("scope", scope)
        .`when`().post("/oauth2/token")
        .then()
        .statusCode(200)
        .extract().path("access_token")
}
