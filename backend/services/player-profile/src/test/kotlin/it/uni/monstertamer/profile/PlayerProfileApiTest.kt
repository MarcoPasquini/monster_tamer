package it.uni.monstertamer.profile

import com.fasterxml.jackson.databind.ObjectMapper
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import it.uni.monstertamer.profile.adapter.inbound.rest.mapper.ProfileRestMapper
import it.uni.monstertamer.profile.application.port.outbound.PlayerProfileRepository
import it.uni.monstertamer.profile.application.usecase.RecoverGameInitializationsUseCase
import it.uni.monstertamer.profile.application.usecase.TransactionRunner
import jakarta.inject.Inject
import jakarta.persistence.EntityManager
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.notNullValue
import org.hamcrest.CoreMatchers.nullValue
import org.hamcrest.Matchers.contains
import org.hamcrest.Matchers.greaterThanOrEqualTo
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.net.URI
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.time.Instant
import java.util.UUID
import java.util.concurrent.Callable
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

@QuarkusTest
@TestProfile(PlayerProfileTestProfile::class)
class PlayerProfileApiTest {
    @Inject
    lateinit var playerProfileRepository: PlayerProfileRepository

    @Inject
    lateinit var recoverGameInitializations: RecoverGameInitializationsUseCase

    @Inject
    lateinit var entityManager: EntityManager

    @Inject
    lateinit var transactionRunner: TransactionRunner

    private val httpClient = HttpClient.newHttpClient()
    private val objectMapper = ObjectMapper()

    @BeforeEach
    fun resetUpstreamStub() {
        setStubMode("RESET")
    }

    @Test
    fun `authentication audience scopes correlation ID cache control and malformed errors follow security contract`() {
        val playerId = UUID.randomUUID()
        val validToken = TestJwtTokens.sign(subject = playerId.toString(), scope = "game:read game:write")
        val readOnlyToken = TestJwtTokens.sign(subject = playerId.toString(), scope = "game:read")
        val writeOnlyToken = TestJwtTokens.sign(subject = playerId.toString(), scope = "game:write")
        val expiredToken = TestJwtTokens.sign(
            subject = playerId.toString(),
            expiresAt = Instant.now().minusSeconds(60),
        )
        val wrongIssuer = TestJwtTokens.sign(subject = playerId.toString(), issuer = "https://evil.example")
        val wrongAudience = TestJwtTokens.sign(subject = playerId.toString(), audience = "collection-team-internal")
        val serviceToken = TestJwtTokens.signService(clientId = "economy-progression", scope = "collection:write")
        val missingSub = TestJwtTokens.sign(subject = null)
        val nonUuidSub = TestJwtTokens.sign(subject = "not-a-uuid")
        val tampered = TestJwtTokens.tamper(validToken)

        given().`when`().get("/api/v1/players/me").then().statusCode(401)
        given().`when`().get("/api/v1/friends").then().statusCode(401)
        given().header("Authorization", "Bearer $expiredToken").`when`().get("/api/v1/players/me").then().statusCode(401)
        given().header("Authorization", "Bearer $wrongIssuer").`when`().get("/api/v1/players/me").then().statusCode(401)
        given().header("Authorization", "Bearer $wrongAudience").`when`().get("/api/v1/players/me").then().statusCode(401)
        given().header("Authorization", "Bearer $serviceToken").`when`().get("/api/v1/players/me").then().statusCode(401)
        given().header("Authorization", "Bearer $tampered").`when`().get("/api/v1/players/me").then().statusCode(401)
        given().header("Authorization", "Bearer $missingSub").`when`().get("/api/v1/players/me").then().statusCode(401)

        given()
            .header("Authorization", "Bearer $nonUuidSub")
            .`when`().get("/api/v1/players/me")
            .then()
            .statusCode(401)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("UNAUTHORIZED"))

        val corrId = "corr-scope-check-1234"
        given()
            .header("Authorization", "Bearer $readOnlyToken")
            .header("X-Correlation-ID", corrId)
            .`when`().get("/api/v1/players/me")
            .then()
            .statusCode(200)
            .header("X-Correlation-ID", equalTo(corrId))
            .header("Cache-Control", equalTo("no-store"))

        given()
            .header("Authorization", "Bearer $readOnlyToken")
            .header("X-Correlation-ID", corrId)
            .contentType(ContentType.JSON)
            .body("""{"displayName":"Blocked"}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(403)
            .contentType(containsString("application/problem+json"))
            .header("X-Correlation-ID", equalTo(corrId))
            .header("WWW-Authenticate", containsString("game:write"))
            .body("code", equalTo("INSUFFICIENT_SCOPE"))
            .body("correlationId", equalTo(corrId))

        given()
            .header("Authorization", "Bearer $writeOnlyToken")
            .`when`().get("/api/v1/players/me")
            .then()
            .statusCode(403)
            .contentType(containsString("application/problem+json"))
            .header("WWW-Authenticate", containsString("game:read"))
            .body("code", equalTo("INSUFFICIENT_SCOPE"))

        given()
            .header("Authorization", "Bearer $validToken")
            .contentType(ContentType.JSON)
            .body("{invalid-json")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(400)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("MALFORMED_REQUEST"))

        // Unknown / internal fields rejected with 400 MALFORMED_REQUEST
        given()
            .header("Authorization", "Bearer $validToken")
            .contentType(ContentType.JSON)
            .body("""{"displayName":"Ash","initialized":true}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(400)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("MALFORMED_REQUEST"))

        given()
            .header("Authorization", "Bearer $validToken")
            .contentType(ContentType.JSON)
            .body("""{"displayNamePresent":true}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(400)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("MALFORMED_REQUEST"))

        given()
            .header("Authorization", "Bearer $validToken")
            .`when`().delete("/api/v1/players/me")
            .then()
            .statusCode(405)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("METHOD_NOT_ALLOWED"))
    }

    @Test
    fun `openapi contract hides internal PATCH presence tracking fields`() {
        val openApiJson = given()
            .queryParam("format", "json")
            .`when`().get("/q/openapi")
            .then()
            .statusCode(200)
            .extract().asString()

        val root = objectMapper.readTree(openApiJson)
        val patchSchema = root.path("components").path("schemas").path("UpdateMyProfileRequest")
        val propertyNames = patchSchema.path("properties").fieldNames().asSequence().toSet()

        assertEquals(
            setOf("displayName", "avatarId", "timezone", "expectedVersion"),
            propertyNames,
        )
        assertFalse(openApiJson.contains("displayNamePresent"))
        assertFalse(openApiJson.contains("avatarIdPresent"))
        assertFalse(openApiJson.contains("timezonePresent"))
        assertFalse(openApiJson.contains("presentFields"))
        assertFalse(openApiJson.contains("/api/v1/players/factions"))
    }

    @Test
    fun `profile endpoints enforce read-only GET ownership PATCH absence vs null and US-04 rules`() {
        val playerA = UUID.randomUUID()
        val playerB = UUID.randomUUID()
        val tokenA = TestJwtTokens.sign(subject = playerA.toString(), preferredUsername = "ash_ketchum")

        val avatarsJson = given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/players/avatars")
            .then()
            .statusCode(200)
            .body("avatars", hasSize<Any>(4))
            .body(
                "avatars.code",
                contains("moon-traveler", "mushroom-scout", "cactus-ranger", "kettle-explorer"),
            )
            .extract().jsonPath()

        val avatarId = avatarsJson.getString("avatars[0].id")
        val avatarImageKeys = avatarsJson.getList<String>("avatars.imageKey")
        val avatarImageUrls = avatarsJson.getList<String>("avatars.imageUrl")
        assertTrue(avatarImageKeys.all { it.startsWith("avatars/") && it.endsWith(".png") })
        assertTrue(avatarImageUrls.all { it.contains("/api/v1/players/assets/avatars/") && it.endsWith(".png") })
        assertEquals(
            "https://cdn.monsters.example.com/avatars/moon-traveler.png",
            ProfileRestMapper.resolveAssetUrl("https://cdn.monsters.example.com/", "avatars/moon-traveler.png"),
        )

        // Every active avatar imageUrl is served publicly with 200 image/png and immutable Cache-Control
        for (imageKey in avatarImageKeys) {
            val fileName = imageKey.removePrefix("avatars/")
            val pngBytes = given()
                .`when`().get("/api/v1/players/assets/avatars/$fileName")
                .then()
                .statusCode(200)
                .contentType(containsString("image/png"))
                .header("Cache-Control", equalTo("public, max-age=31536000, immutable"))
                .extract().asByteArray()
            assertTrue(pngBytes.size > 8, "PNG asset $fileName should contain image bytes")
            assertEquals(0x89.toByte(), pngBytes[0])
            assertEquals('P'.code.toByte(), pngBytes[1])
            assertEquals('N'.code.toByte(), pngBytes[2])
            assertEquals('G'.code.toByte(), pngBytes[3])
        }

        // Invalid asset filenames and traversal attempts return 400 VALIDATION_FAILED; missing valid name returns 404
        given()
            .`when`().get("/api/v1/players/assets/avatars/invalid.txt")
            .then()
            .statusCode(400)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("VALIDATION_FAILED"))
            .body("fieldErrors.fileName", notNullValue())

        given()
            .urlEncodingEnabled(false)
            .`when`().get("/api/v1/players/assets/avatars/..%2Fsecret.png")
            .then()
            .statusCode(400)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("VALIDATION_FAILED"))

        given()
            .`when`().get("/api/v1/players/assets/avatars/does-not-exist.png")
            .then()
            .statusCode(404)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("RESOURCE_NOT_FOUND"))

        given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/players/factions")
            .then()
            .statusCode(404)

        given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/players/me")
            .then()
            .statusCode(200)
            .body("playerId", equalTo(playerA.toString()))
            .body("username", equalTo("ash_ketchum"))
            .body("displayName", nullValue())
            .body("timezone", equalTo("UTC"))
            .body("initialized", equalTo(false))
            .body("initializationStatus", equalTo("NOT_STARTED"))
            .body("version", equalTo(0))
        assertNull(playerProfileRepository.findByPlayerId(playerA))

        given()
            .header("Authorization", "Bearer $tokenA")
            .queryParam("playerId", playerB.toString())
            .`when`().get("/api/v1/players/me")
            .then()
            .statusCode(200)
            .body("playerId", equalTo(playerA.toString()))

        given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/players/$playerB")
            .then()
            .statusCode(404)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("RESOURCE_NOT_FOUND"))

        given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body("{}")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(400)
            .body("code", equalTo("VALIDATION_FAILED"))

        given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body(
                """{"displayName":"Nicolò Élodie José","avatarId":"$avatarId","timezone":"Europe/Rome","expectedVersion":0}""",
            )
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(200)
            .body("username", equalTo("ash_ketchum"))
            .body("displayName", equalTo("Nicolò Élodie José"))
            .body("avatar.id", equalTo(avatarId))
            .body("avatar.imageUrl", containsString("/api/v1/players/assets/avatars/"))
            .body("timezone", equalTo("Europe/Rome"))
            .body("version", equalTo(1))

        given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body("""{"displayName":"<script>x</script>"}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(400)
            .body("code", equalTo("VALIDATION_FAILED"))
            .body("fieldErrors.displayName", notNullValue())

        given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body("""{"displayName":null}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(400)
            .body("code", equalTo("VALIDATION_FAILED"))

        given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body("""{"avatarId":null,"expectedVersion":1}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(200)
            .body("username", equalTo("ash_ketchum"))
            .body("displayName", equalTo("Nicolò Élodie José"))
            .body("avatar", nullValue())
            .body("timezone", equalTo("Europe/Rome"))
            .body("version", equalTo(2))

        given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body("""{"avatarId":"${UUID.randomUUID()}"}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(422)
            .body("code", equalTo("INVALID_AVATAR"))

        given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body("""{"avatarId":"61111111-1111-4111-8111-000000000005"}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(422)
            .body("code", equalTo("INVALID_AVATAR"))

        given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body("""{"factionId":"${UUID.randomUUID()}"}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(400)
            .body("code", equalTo("MALFORMED_REQUEST"))

        given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body("""{"displayName":"New Name","expectedVersion":1}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(409)
            .body("code", equalTo("PROFILE_VERSION_CONFLICT"))
    }

    @Test
    fun `game initialization orchestrates Collection and Economy service-to-service commands with forward recovery and idempotency`() {
        val playerId = UUID.randomUUID()
        val token = TestJwtTokens.sign(subject = playerId.toString())
        val corrId = "corr-init-workflow-01"

        given()
            .header("Authorization", "Bearer $token")
            .contentType(ContentType.JSON)
            .body("""{"starterSpeciesIds":["${StubUpstreamServerResource.PYROKIT_SPECIES_ID}"]}""")
            .`when`().post("/api/v1/players/me/initialization")
            .then()
            .statusCode(400)
            .body("code", equalTo("VALIDATION_FAILED"))
            .body("fieldErrors['Idempotency-Key']", notNullValue())

        // Step 1: Collection persistent failure -> 503 COLLECTION_UNAVAILABLE, status stays PENDING, profile NOT yet mutated
        setStubMode("COLLECTION_PERSISTENT_FAIL")
        val initKey = "init-${UUID.randomUUID()}"
        val initBody = """{"starterSpeciesIds":["${StubUpstreamServerResource.PYROKIT_SPECIES_ID}"],"displayName":"Red Tamer","avatarId":"61111111-1111-4111-8111-000000000001"}"""

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", initKey)
            .header("X-Correlation-ID", corrId)
            .contentType(ContentType.JSON)
            .body(initBody)
            .`when`().post("/api/v1/players/me/initialization")
            .then()
            .statusCode(503)
            .body("code", equalTo("COLLECTION_UNAVAILABLE"))

        val pendingOpId = given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/players/me/initialization")
            .then()
            .statusCode(200)
            .body("status", equalTo("PENDING"))
            .body("initialized", equalTo(false))
            .body("attemptCount", equalTo(1))
            .extract().jsonPath().getString("operationId")

        // Step 2: Collection recovers, Economy fails -> 503 ECONOMY_UNAVAILABLE, status commits STARTER_GRANTED
        setStubMode("COLLECTION_NORMAL")
        setStubMode("ECONOMY_PERSISTENT_FAIL")

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", initKey)
            .header("X-Correlation-ID", corrId)
            .contentType(ContentType.JSON)
            .body(initBody)
            .`when`().post("/api/v1/players/me/initialization")
            .then()
            .statusCode(503)
            .body("code", equalTo("ECONOMY_UNAVAILABLE"))

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/players/me/initialization")
            .then()
            .statusCode(200)
            .body("operationId", equalTo(pendingOpId))
            .body("status", equalTo("STARTER_GRANTED"))
            .body("initialized", equalTo(false))
            .body("grantedStarters", hasSize<Any>(1))
            .body("grantedStarters[0].speciesCode", equalTo("pyrokit"))

        val statsBeforeFinalRetry = getStubStats()
        val collectionCallsBeforeFinal = statsBeforeFinalRetry["collectionCalls"] as Int

        // Step 3: Economy recovers -> retry SKIPS Collection completely, persists wallet via service token, and marks COMPLETED
        setStubMode("ECONOMY_NORMAL")
        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", initKey)
            .header("X-Correlation-ID", corrId)
            .contentType(ContentType.JSON)
            .body(initBody)
            .`when`().post("/api/v1/players/me/initialization")
            .then()
            .statusCode(201)
            .body("operationId", equalTo(pendingOpId))
            .body("status", equalTo("COMPLETED"))
            .body("replayed", equalTo(false))
            .body("profile.initialized", equalTo(true))
            .body("profile.displayName", equalTo("Red Tamer"))
            .body("profile.avatar.code", equalTo("moon-traveler"))
            .body("grantedStarters", hasSize<Any>(1))
            .body("walletOperationId", notNullValue())
            .body("walletBalanceCoins", equalTo(0))

        val statsAfterComplete = getStubStats()
        assertEquals(collectionCallsBeforeFinal, statsAfterComplete["collectionCalls"])
        val collectionHeaders = statsAfterComplete["collectionHeaders"] as List<*>
        val economyHeaders = statsAfterComplete["economyHeaders"] as List<*>
        val persistedWallets = statsAfterComplete["persistedWallets"] as List<*>
        assertTrue(collectionHeaders.any { it.toString().contains("auth=true|key=$pendingOpId|corr=$corrId") })
        assertTrue(economyHeaders.any { it.toString().contains("auth=true|key=$pendingOpId|corr=$corrId") })
        assertTrue(persistedWallets.contains(playerId.toString()))

        // Step 4: Idempotent replay returns stored 201 result with zero upstream calls
        val economyCallsAfterComplete = statsAfterComplete["economyCalls"] as Int
        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", initKey)
            .contentType(ContentType.JSON)
            .body(initBody)
            .`when`().post("/api/v1/players/me/initialization")
            .then()
            .statusCode(201)
            .body("operationId", equalTo(pendingOpId))
            .body("replayed", equalTo(true))

        val statsAfterReplay = getStubStats()
        assertEquals(collectionCallsBeforeFinal, statsAfterReplay["collectionCalls"])
        assertEquals(economyCallsAfterComplete, statsAfterReplay["economyCalls"])

        // Step 5: Same key with different payload -> 409 IDEMPOTENCY_KEY_REUSED
        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", initKey)
            .contentType(ContentType.JSON)
            .body("""{"starterSpeciesIds":["${StubUpstreamServerResource.AQUAFIN_SPECIES_ID}"]}""")
            .`when`().post("/api/v1/players/me/initialization")
            .then()
            .statusCode(409)
            .body("code", equalTo("IDEMPOTENCY_KEY_REUSED"))

        // Step 6: New key after completion -> 409 GAME_ALREADY_INITIALIZED
        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", "init-second-${UUID.randomUUID()}")
            .contentType(ContentType.JSON)
            .body(initBody)
            .`when`().post("/api/v1/players/me/initialization")
            .then()
            .statusCode(409)
            .body("code", equalTo("GAME_ALREADY_INITIALIZED"))
    }

    @Test
    fun `permanent rejection preserves untouched profile background recovery completes abandoned ops and concurrent lease is enforced`() {
        // 1. Permanent Collection rejection (422 UNKNOWN_SPECIES) leaves profile completely untouched
        val player1 = UUID.randomUUID()
        val token1 = TestJwtTokens.sign(subject = player1.toString())
        val avatar1 = "61111111-1111-4111-8111-000000000001"
        val avatar2 = "61111111-1111-4111-8111-000000000002"

        given()
            .header("Authorization", "Bearer $token1")
            .header("Idempotency-Key", "init-bad-${UUID.randomUUID()}")
            .contentType(ContentType.JSON)
            .body("""{"starterSpeciesIds":["${StubUpstreamServerResource.UNKNOWN_SPECIES_ID}"],"displayName":"Do Not Save","avatarId":"$avatar1"}""")
            .`when`().post("/api/v1/players/me/initialization")
            .then()
            .statusCode(422)
            .body("code", equalTo("UNKNOWN_SPECIES"))

        // Verify profile still has NO displayName and NO avatar selected!
        given()
            .header("Authorization", "Bearer $token1")
            .`when`().get("/api/v1/players/me")
            .then()
            .statusCode(200)
            .body("initialized", equalTo(false))
            .body("displayName", nullValue())
            .body("avatar", nullValue())

        // Retry with valid species AND a different avatar succeeds cleanly
        given()
            .header("Authorization", "Bearer $token1")
            .header("Idempotency-Key", "init-good-${UUID.randomUUID()}")
            .contentType(ContentType.JSON)
            .body("""{"starterSpeciesIds":["${StubUpstreamServerResource.PYROKIT_SPECIES_ID}"],"displayName":"Real Name","avatarId":"$avatar2"}""")
            .`when`().post("/api/v1/players/me/initialization")
            .then()
            .statusCode(201)
            .body("status", equalTo("COMPLETED"))
            .body("profile.displayName", equalTo("Real Name"))
            .body("profile.avatar.id", equalTo(avatar2))

        // 2. Background recovery runner completes an abandoned STARTER_GRANTED operation without any user JWT
        val player2 = UUID.randomUUID()
        val token2 = TestJwtTokens.sign(subject = player2.toString())
        val key2 = "init-bg-${UUID.randomUUID()}"
        setStubMode("ECONOMY_PERSISTENT_FAIL")

        given()
            .header("Authorization", "Bearer $token2")
            .header("Idempotency-Key", key2)
            .contentType(ContentType.JSON)
            .body("""{"starterSpeciesIds":["${StubUpstreamServerResource.PYROKIT_SPECIES_ID}"],"displayName":"Auto Recovered","avatarId":"$avatar1"}""")
            .`when`().post("/api/v1/players/me/initialization")
            .then()
            .statusCode(503)
            .body("code", equalTo("ECONOMY_UNAVAILABLE"))

        // Expire next_attempt_at so recovery runner picks it up immediately
        transactionRunner.inNewTransaction {
            entityManager.createNativeQuery(
                "UPDATE player_profile.game_initializations SET next_attempt_at = NOW() - INTERVAL '5 seconds' WHERE player_id = :playerId",
            ).setParameter("playerId", player2).executeUpdate()
        }

        setStubMode("ECONOMY_NORMAL")
        assertTrue(recoverGameInitializations.recoverBatch() >= 1)

        given()
            .header("Authorization", "Bearer $token2")
            .`when`().get("/api/v1/players/me")
            .then()
            .statusCode(200)
            .body("initialized", equalTo(true))
            .body("displayName", equalTo("Auto Recovered"))
            .body("avatar.id", equalTo(avatar1))

        // 3. Concurrent in-flight initialization while Collection holds first request -> second gets 409 INITIALIZATION_IN_PROGRESS
        val player3 = UUID.randomUUID()
        val token3 = TestJwtTokens.sign(subject = player3.toString())
        val key3 = "init-concurrent-${UUID.randomUUID()}"
        val body3 = """{"starterSpeciesIds":["${StubUpstreamServerResource.PYROKIT_SPECIES_ID}"]}"""
        setStubMode("HOLD_COLLECTION")
        val executor = Executors.newSingleThreadExecutor()
        try {
            val inFlight = executor.submit(
                Callable {
                    given()
                        .header("Authorization", "Bearer $token3")
                        .header("Idempotency-Key", key3)
                        .contentType(ContentType.JSON)
                        .body(body3)
                        .`when`().post("/api/v1/players/me/initialization")
                        .statusCode
                },
            )
            waitUntilCollectionHeld()

            given()
                .header("Authorization", "Bearer $token3")
                .header("Idempotency-Key", key3)
                .contentType(ContentType.JSON)
                .body(body3)
                .`when`().post("/api/v1/players/me/initialization")
                .then()
                .statusCode(409)
                .body("code", equalTo("INITIALIZATION_IN_PROGRESS"))

            setStubMode("RELEASE")
            assertEquals(201, inFlight.get(10, TimeUnit.SECONDS))
        } finally {
            setStubMode("RELEASE")
            executor.shutdownNow()
        }
    }

    @Test
    fun `US-28 searches only initialized players by projected preferred_username reports exact totalCount omits uninitialized targets and accepts idempotently`() {
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()
        val charlie = UUID.randomUUID()
        val initializedOnly = UUID.randomUUID()
        val patchedOnly = UUID.randomUUID()
        val failedInit = UUID.randomUUID()
        val neverTouched = UUID.randomUUID()
        val suffix = UUID.randomUUID().toString().take(6)
        val tokenAlice = TestJwtTokens.sign(subject = alice.toString(), preferredUsername = "alice_$suffix")
        val tokenBob = TestJwtTokens.sign(subject = bob.toString(), preferredUsername = "bob_$suffix")
        val tokenCharlie = TestJwtTokens.sign(subject = charlie.toString(), preferredUsername = "charlie_$suffix")
        val tokenInitializedOnly = TestJwtTokens.sign(
            subject = initializedOnly.toString(),
            preferredUsername = "initonly_$suffix",
        )
        val tokenPatchedOnly = TestJwtTokens.sign(
            subject = patchedOnly.toString(),
            preferredUsername = "patched_$suffix",
        )
        val tokenFailedInit = TestJwtTokens.sign(
            subject = failedInit.toString(),
            preferredUsername = "failed_$suffix",
        )
        val tokenNeverTouched = TestJwtTokens.sign(
            subject = neverTouched.toString(),
            preferredUsername = "inactive_$suffix",
        )

        // GET /api/v1/players/me stays strictly read-only and does NOT project username or create a profile row
        given().header("Authorization", "Bearer $tokenNeverTouched").`when`().get("/api/v1/players/me")
            .then().statusCode(200)
        assertNull(playerProfileRepository.findByPlayerId(neverTouched))

        // Patched-only and permanently failed-initialization accounts keep initialized=false and remain hidden
        given().header("Authorization", "Bearer $tokenPatchedOnly").contentType(ContentType.JSON)
            .body("""{"displayName":"Patched Only"}""").`when`().patch("/api/v1/players/me").then().statusCode(200)
        given().header("Authorization", "Bearer $tokenFailedInit")
            .header("Idempotency-Key", "failed-init-$suffix")
            .contentType(ContentType.JSON)
            .body("""{"starterSpeciesIds":["51111111-1111-4111-8111-999999999999"]}""")
            .`when`().post("/api/v1/players/me/initialization").then().statusCode(422)

        // Alice, Bob, Charlie, and initializedOnly complete first-time initialization (initialized=true)
        given().header("Authorization", "Bearer $tokenAlice")
            .header("Idempotency-Key", "init-alice-$suffix")
            .contentType(ContentType.JSON)
            .body("""{"starterSpeciesIds":["${StubUpstreamServerResource.PYROKIT_SPECIES_ID}"],"displayName":"Alice Display"}""")
            .`when`().post("/api/v1/players/me/initialization").then().statusCode(201)
        given().header("Authorization", "Bearer $tokenBob")
            .header("Idempotency-Key", "init-bob-$suffix")
            .contentType(ContentType.JSON)
            .body("""{"starterSpeciesIds":["${StubUpstreamServerResource.PYROKIT_SPECIES_ID}"],"displayName":"Bob Display"}""")
            .`when`().post("/api/v1/players/me/initialization").then().statusCode(201)
        given().header("Authorization", "Bearer $tokenCharlie")
            .header("Idempotency-Key", "init-charlie-$suffix")
            .contentType(ContentType.JSON)
            .body("""{"starterSpeciesIds":["${StubUpstreamServerResource.PYROKIT_SPECIES_ID}"]}""")
            .`when`().post("/api/v1/players/me/initialization").then().statusCode(201)
        given().header("Authorization", "Bearer $tokenInitializedOnly")
            .header("Idempotency-Key", "init-only-$suffix")
            .contentType(ContentType.JSON)
            .body("""{"starterSpeciesIds":["${StubUpstreamServerResource.PYROKIT_SPECIES_ID}"]}""")
            .`when`().post("/api/v1/players/me/initialization").then().statusCode(201)

        // Case 1 + [P3]: Search with limit=2 across 3 initialized other accounts returns 2 items AND totalCount=3
        // (omitting Alice, neverTouched, patchedOnly, and failedInit)
        given()
            .header("Authorization", "Bearer $tokenAlice")
            .queryParam("query", suffix)
            .queryParam("limit", 2)
            .`when`().get("/api/v1/players/search")
            .then()
            .statusCode(200)
            .body("players", hasSize<Any>(2))
            .body("totalCount", equalTo(3))

        // Uninitialized accounts (patched-only, failed-init, and never-touched) are omitted from search
        for (hiddenQuery in listOf("patched_$suffix", "failed_$suffix", "inactive_$suffix")) {
            given()
                .header("Authorization", "Bearer $tokenAlice")
                .queryParam("query", hiddenQuery)
                .`when`().get("/api/v1/players/search")
                .then()
                .statusCode(200)
                .body("totalCount", equalTo(0))
                .body("players", hasSize<Any>(0))
        }

        // Player initialized without a displayName is searchable by projected preferred_username and invitable
        given()
            .header("Authorization", "Bearer $tokenAlice")
            .queryParam("query", "initonly_$suffix")
            .`when`().get("/api/v1/players/search")
            .then()
            .statusCode(200)
            .body("totalCount", equalTo(1))
            .body("players[0].player.playerId", equalTo(initializedOnly.toString()))
            .body("players[0].player.username", equalTo("initonly_$suffix"))
            .body("players[0].player.displayName", nullValue())

        given()
            .header("Authorization", "Bearer $tokenAlice")
            .contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"$initializedOnly"}""")
            .`when`().post("/api/v1/friends/requests")
            .then()
            .statusCode(201)
            .body("status", equalTo("PENDING"))
            .body("otherPlayer.username", equalTo("initonly_$suffix"))

        // Case 3 (US-33): Uninitialized senders are rejected with 422 PLAYER_NOT_INITIALIZED without creating profile rows
        given()
            .header("Authorization", "Bearer $tokenNeverTouched")
            .contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"$alice"}""")
            .`when`().post("/api/v1/friends/requests")
            .then()
            .statusCode(422)
            .body("code", equalTo("PLAYER_NOT_INITIALIZED"))
        assertNull(playerProfileRepository.findByPlayerId(neverTouched))

        given()
            .header("Authorization", "Bearer $tokenPatchedOnly")
            .contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"$alice"}""")
            .`when`().post("/api/v1/friends/requests")
            .then()
            .statusCode(422)
            .body("code", equalTo("PLAYER_NOT_INITIALIZED"))

        // Case 7: Self-friend -> 422 CANNOT_FRIEND_SELF; uninitialized/unknown target -> 404 PLAYER_NOT_FOUND
        given()
            .header("Authorization", "Bearer $tokenAlice")
            .contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"$alice"}""")
            .`when`().post("/api/v1/friends/requests")
            .then()
            .statusCode(422)
            .body("code", equalTo("CANNOT_FRIEND_SELF"))

        for (uninitializedTarget in listOf(neverTouched, patchedOnly, failedInit, UUID.randomUUID())) {
            given()
                .header("Authorization", "Bearer $tokenAlice")
                .contentType(ContentType.JSON)
                .body("""{"targetPlayerId":"$uninitializedTarget"}""")
                .`when`().post("/api/v1/friends/requests")
                .then()
                .statusCode(404)
                .body("code", equalTo("PLAYER_NOT_FOUND"))
        }

        // Case 2: Alice sends friend request to Bob
        val requestId1 = given()
            .header("Authorization", "Bearer $tokenAlice")
            .contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"$bob"}""")
            .`when`().post("/api/v1/friends/requests")
            .then()
            .statusCode(201)
            .body("status", equalTo("PENDING"))
            .body("requesterId", equalTo(alice.toString()))
            .body("addresseeId", equalTo(bob.toString()))
            .body("otherPlayer.username", equalTo("bob_$suffix"))
            .body("otherPlayer.displayName", equalTo("Bob Display"))
            .extract().jsonPath().getString("friendshipId")

        // Duplicate same & reverse direction -> 409 FRIEND_REQUEST_ALREADY_EXISTS
        given().header("Authorization", "Bearer $tokenAlice").contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"$bob"}""").`when`().post("/api/v1/friends/requests")
            .then().statusCode(409).body("code", equalTo("FRIEND_REQUEST_ALREADY_EXISTS"))
        given().header("Authorization", "Bearer $tokenBob").contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"$alice"}""").`when`().post("/api/v1/friends/requests")
            .then().statusCode(409).body("code", equalTo("FRIEND_REQUEST_ALREADY_EXISTS"))

        // Case 5: Alice sees sentRequests (newbie + bob), Bob sees receivedRequests, Charlie sees none
        given().header("Authorization", "Bearer $tokenAlice").`when`().get("/api/v1/friends")
            .then().statusCode(200)
            .body("sentRequests", hasSize<Any>(2))
            .body("receivedRequests", hasSize<Any>(0))
            .body("friends", hasSize<Any>(0))
        given().header("Authorization", "Bearer $tokenBob").`when`().get("/api/v1/friends")
            .then().statusCode(200)
            .body("receivedRequests", hasSize<Any>(1))
            .body("sentRequests", hasSize<Any>(0))
            .body("friends", hasSize<Any>(0))
        given().header("Authorization", "Bearer $tokenCharlie").`when`().get("/api/v1/friends")
            .then().statusCode(200)
            .body("friends", hasSize<Any>(0))
            .body("receivedRequests", hasSize<Any>(0))
            .body("sentRequests", hasSize<Any>(0))

        // Case 8: Unauthorized operations blocked with 403 OWNERSHIP_VIOLATION
        given().header("Authorization", "Bearer $tokenCharlie").`when`().get("/api/v1/friends/requests/$requestId1")
            .then().statusCode(403).body("code", equalTo("OWNERSHIP_VIOLATION"))
        given().header("Authorization", "Bearer $tokenCharlie").`when`().post("/api/v1/friends/requests/$requestId1/accept")
            .then().statusCode(403).body("code", equalTo("OWNERSHIP_VIOLATION"))
        given().header("Authorization", "Bearer $tokenAlice").`when`().post("/api/v1/friends/requests/$requestId1/accept")
            .then().statusCode(403).body("code", equalTo("OWNERSHIP_VIOLATION"))
        given().header("Authorization", "Bearer $tokenAlice").`when`().post("/api/v1/friends/requests/$requestId1/decline")
            .then().statusCode(403).body("code", equalTo("OWNERSHIP_VIOLATION"))
        given().header("Authorization", "Bearer $tokenBob").`when`().delete("/api/v1/friends/requests/$requestId1")
            .then().statusCode(403).body("code", equalTo("OWNERSHIP_VIOLATION"))

        // Case 4: Decline & Cancel allow future re-invites
        given().header("Authorization", "Bearer $tokenBob").`when`().post("/api/v1/friends/requests/$requestId1/decline")
            .then().statusCode(204)
        val requestId2 = given().header("Authorization", "Bearer $tokenAlice").contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"$bob"}""").`when`().post("/api/v1/friends/requests")
            .then().statusCode(201).extract().jsonPath().getString("friendshipId")
        given().header("Authorization", "Bearer $tokenAlice").`when`().delete("/api/v1/friends/requests/$requestId2")
            .then().statusCode(204)

        // Case 3 + [P2]: Accept is idempotent on retry for Bob while still 403 for Alice & Charlie
        val requestId3 = given().header("Authorization", "Bearer $tokenAlice").contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"$bob"}""").`when`().post("/api/v1/friends/requests")
            .then().statusCode(201).extract().jsonPath().getString("friendshipId")

        val acceptedAt = given().header("Authorization", "Bearer $tokenBob")
            .`when`().post("/api/v1/friends/requests/$requestId3/accept")
            .then().statusCode(200)
            .body("status", equalTo("ACCEPTED"))
            .body("acceptedAt", notNullValue())
            .extract().jsonPath().getString("acceptedAt")

        given().header("Authorization", "Bearer $tokenBob")
            .`when`().post("/api/v1/friends/requests/$requestId3/accept")
            .then().statusCode(200)
            .body("status", equalTo("ACCEPTED"))
            .body("acceptedAt", equalTo(acceptedAt))

        given().header("Authorization", "Bearer $tokenAlice")
            .`when`().post("/api/v1/friends/requests/$requestId3/accept")
            .then().statusCode(403).body("code", equalTo("OWNERSHIP_VIOLATION"))
        given().header("Authorization", "Bearer $tokenCharlie")
            .`when`().post("/api/v1/friends/requests/$requestId3/accept")
            .then().statusCode(403).body("code", equalTo("OWNERSHIP_VIOLATION"))

        given().header("Authorization", "Bearer $tokenAlice").`when`().get("/api/v1/friends")
            .then().statusCode(200).body("friends", hasSize<Any>(1))
            .body("friends[0].otherPlayer.playerId", equalTo(bob.toString()))
            .body("friends[0].otherPlayer.username", equalTo("bob_$suffix"))
        given().header("Authorization", "Bearer $tokenBob").`when`().get("/api/v1/friends")
            .then().statusCode(200).body("friends", hasSize<Any>(1))
            .body("friends[0].otherPlayer.playerId", equalTo(alice.toString()))
            .body("friends[0].otherPlayer.username", equalTo("alice_$suffix"))

        given().header("Authorization", "Bearer $tokenAlice").contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"$bob"}""").`when`().post("/api/v1/friends/requests")
            .then().statusCode(409).body("code", equalTo("ALREADY_FRIENDS"))

        // Case 6: Remove friend clears both players' lists
        given().header("Authorization", "Bearer $tokenAlice").`when`().delete("/api/v1/friends/$bob")
            .then().statusCode(204)
        given().header("Authorization", "Bearer $tokenAlice").`when`().get("/api/v1/friends")
            .then().statusCode(200).body("friends", hasSize<Any>(0))
        given().header("Authorization", "Bearer $tokenBob").`when`().get("/api/v1/friends")
            .then().statusCode(200).body("friends", hasSize<Any>(0))

        // Health, OpenAPI & Metrics
        given().`when`().get("/q/health/ready").then().statusCode(200)
        given().`when`().get("/q/openapi").then().statusCode(200)
            .body(containsString("/api/v1/players/me"))
            .body(containsString("/api/v1/friends"))
            .body(containsString("bearerAuth"))
        given().`when`().get("/q/metrics").then().statusCode(200).body(containsString("jvm_"))
        assertTrue(getStubStats()["tokenRequests"] as Int >= 0)
    }

    private fun setStubMode(mode: String) {
        val baseUrl = System.getProperty(StubUpstreamServerResource.UPSTREAM_URL_PROPERTY)
        val request = HttpRequest.newBuilder(URI.create("$baseUrl/__test/mode"))
            .POST(HttpRequest.BodyPublishers.ofString(mode))
            .build()
        val response = httpClient.send(request, HttpResponse.BodyHandlers.ofString())
        assertEquals(200, response.statusCode())
    }

    private fun waitUntilCollectionHeld() {
        val baseUrl = System.getProperty(StubUpstreamServerResource.UPSTREAM_URL_PROPERTY)
        val request = HttpRequest.newBuilder(URI.create("$baseUrl/__test/wait-held")).GET().build()
        val response = httpClient.send(request, HttpResponse.BodyHandlers.ofString())
        assertEquals(200, response.statusCode())
    }

    private fun getStubStats(): Map<String, Any> {
        val baseUrl = System.getProperty(StubUpstreamServerResource.UPSTREAM_URL_PROPERTY)
        return given().`when`().get("$baseUrl/__test/mode")
            .then().statusCode(200)
            .body("tokenRequests", greaterThanOrEqualTo(0))
            .extract().jsonPath().getMap("")
    }
}
