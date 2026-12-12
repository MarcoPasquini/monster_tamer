package it.uni.monstertamer.profile

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import io.restassured.http.ContentType
import it.uni.monstertamer.profile.application.port.outbound.PlayerProfileRepository
import jakarta.inject.Inject
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.notNullValue
import org.hamcrest.CoreMatchers.nullValue
import org.hamcrest.Matchers.greaterThanOrEqualTo
import org.hamcrest.Matchers.hasItem
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.Assertions.assertEquals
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

    private val httpClient = HttpClient.newHttpClient()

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

        // Missing or invalid JWTs -> 401
        given().`when`().get("/api/v1/players/me").then().statusCode(401)
        given().`when`().get("/api/v1/friends").then().statusCode(401)
        given().header("Authorization", "Bearer $expiredToken").`when`().get("/api/v1/players/me").then().statusCode(401)
        given().header("Authorization", "Bearer $wrongIssuer").`when`().get("/api/v1/players/me").then().statusCode(401)
        given().header("Authorization", "Bearer $wrongAudience").`when`().get("/api/v1/players/me").then().statusCode(401)
        given().header("Authorization", "Bearer $serviceToken").`when`().get("/api/v1/players/me").then().statusCode(401)
        given().header("Authorization", "Bearer $tampered").`when`().get("/api/v1/players/me").then().statusCode(401)

        // Missing sub is rejected at JWT auth layer -> 401; non-UUID sub -> 401 RFC 9457 Problem Details
        given().header("Authorization", "Bearer $missingSub").`when`().get("/api/v1/players/me").then().statusCode(401)

        given()
            .header("Authorization", "Bearer $nonUuidSub")
            .`when`().get("/api/v1/players/me")
            .then()
            .statusCode(401)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("UNAUTHORIZED"))

        // Read-only token: GET succeeds, PATCH/POST/DELETE -> 403 INSUFFICIENT_SCOPE with WWW-Authenticate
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

        // Write-only token rejected on GET -> 403 INSUFFICIENT_SCOPE
        given()
            .header("Authorization", "Bearer $writeOnlyToken")
            .`when`().get("/api/v1/players/me")
            .then()
            .statusCode(403)
            .contentType(containsString("application/problem+json"))
            .header("WWW-Authenticate", containsString("game:read"))
            .body("code", equalTo("INSUFFICIENT_SCOPE"))

        // Malformed JSON and unknown fields (e.g. client trying to spoof playerId/initialized) -> 400 MALFORMED_REQUEST
        given()
            .header("Authorization", "Bearer $validToken")
            .contentType(ContentType.JSON)
            .body("{invalid-json")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(400)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("MALFORMED_REQUEST"))

        given()
            .header("Authorization", "Bearer $validToken")
            .contentType(ContentType.JSON)
            .body("""{"displayName":"Ash","initialized":true}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(400)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("MALFORMED_REQUEST"))

        // Unsupported HTTP method -> 405 METHOD_NOT_ALLOWED Problem Details
        given()
            .header("Authorization", "Bearer $validToken")
            .`when`().delete("/api/v1/players/me")
            .then()
            .statusCode(405)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("METHOD_NOT_ALLOWED"))
    }

    @Test
    fun `profile endpoints enforce read-only GET ownership PATCH absence vs null and US-04 US-08 rules`() {
        val playerA = UUID.randomUUID()
        val playerB = UUID.randomUUID()
        val tokenA = TestJwtTokens.sign(subject = playerA.toString())
        val tokenB = TestJwtTokens.sign(subject = playerB.toString())

        // Reference catalogs
        val avatarId = given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/players/avatars")
            .then()
            .statusCode(200)
            .body("avatars", hasSize<Any>(6))
            .extract().jsonPath().getString("avatars[0].id")

        val factions = given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/players/factions")
            .then()
            .statusCode(200)
            .body("factions", hasSize<Any>(4))
            .extract().jsonPath().getList<String>("factions.id")

        // GET /me is read-only and never inserts a row
        given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/players/me")
            .then()
            .statusCode(200)
            .body("playerId", equalTo(playerA.toString()))
            .body("displayName", nullValue())
            .body("timezone", equalTo("UTC"))
            .body("initialized", equalTo(false))
            .body("initializationStatus", equalTo("NOT_STARTED"))
            .body("version", equalTo(0))
        assertNull(playerProfileRepository.findByPlayerId(playerA))

        // GET /{playerId} returns 200 for self, 403 OWNERSHIP_VIOLATION for another player (US-05 Case 2)
        given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/players/$playerA")
            .then()
            .statusCode(200)
            .body("playerId", equalTo(playerA.toString()))

        given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/players/$playerB")
            .then()
            .statusCode(403)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("OWNERSHIP_VIOLATION"))

        given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/players/not-a-uuid")
            .then()
            .statusCode(400)
            .body("code", equalTo("VALIDATION_FAILED"))

        // Empty PATCH rejected
        given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body("{}")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(400)
            .body("code", equalTo("VALIDATION_FAILED"))

        // Valid PATCH sets displayName, avatar, faction, timezone (US-04 & US-08)
        given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body(
                """{"displayName":"Ash Ketchum","avatarId":"$avatarId","factionId":"${factions[0]}","timezone":"Europe/Rome","expectedVersion":0}""",
            )
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(200)
            .body("displayName", equalTo("Ash Ketchum"))
            .body("avatar.id", equalTo(avatarId))
            .body("faction.id", equalTo(factions[0]))
            .body("timezone", equalTo("Europe/Rome"))
            .body("version", equalTo(1))

        // Invalid displayName rejected; prior data preserved (US-04 Case 2)
        given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body("""{"displayName":"<script>x</script>"}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(400)
            .body("code", equalTo("VALIDATION_FAILED"))
            .body("fieldErrors.displayName", notNullValue())

        // Explicit null on displayName or timezone rejected; explicit null on avatarId clears avatar; omitted fields stay intact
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
            .body("displayName", equalTo("Ash Ketchum"))
            .body("avatar", nullValue())
            .body("faction.id", equalTo(factions[0]))
            .body("timezone", equalTo("Europe/Rome"))
            .body("version", equalTo(2))

        // Unknown avatar / faction -> 422
        given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body("""{"avatarId":"${UUID.randomUUID()}"}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(422)
            .body("code", equalTo("INVALID_AVATAR"))

        given()
            .header("Authorization", "Bearer $tokenB")
            .contentType(ContentType.JSON)
            .body("""{"factionId":"${UUID.randomUUID()}"}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(422)
            .body("code", equalTo("INVALID_FACTION"))

        // Changing already-selected faction -> 409 FACTION_ALREADY_SELECTED (US-08)
        given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body("""{"factionId":"${factions[1]}"}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(409)
            .body("code", equalTo("FACTION_ALREADY_SELECTED"))

        // Clearing already-selected faction -> 409 FACTION_ALREADY_SELECTED
        given()
            .header("Authorization", "Bearer $tokenA")
            .contentType(ContentType.JSON)
            .body("""{"factionId":null}""")
            .`when`().patch("/api/v1/players/me")
            .then()
            .statusCode(409)
            .body("code", equalTo("FACTION_ALREADY_SELECTED"))

        // Stale optimistic version -> 409 PROFILE_VERSION_CONFLICT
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
    fun `game initialization orchestrates Collection OIDC and Economy user-token propagation with idempotency and forward recovery`() {
        val playerId = UUID.randomUUID()
        val token = TestJwtTokens.sign(subject = playerId.toString())
        val corrId = "corr-init-workflow-01"

        // Missing Idempotency-Key -> 400 VALIDATION_FAILED
        given()
            .header("Authorization", "Bearer $token")
            .contentType(ContentType.JSON)
            .body("""{"starterSpeciesIds":["${StubUpstreamServerResource.PYROKIT_SPECIES_ID}"]}""")
            .`when`().post("/api/v1/players/me/initialization")
            .then()
            .statusCode(400)
            .body("code", equalTo("VALIDATION_FAILED"))
            .body("fieldErrors['Idempotency-Key']", notNullValue())

        // Step 1: Collection persistent failure -> 503 COLLECTION_UNAVAILABLE, status stays PENDING
        setStubMode("COLLECTION_PERSISTENT_FAIL")
        val initKey = "init-${UUID.randomUUID()}"
        val initBody = """{"starterSpeciesIds":["${StubUpstreamServerResource.PYROKIT_SPECIES_ID}"],"displayName":"Red Tamer","factionId":"62222222-2222-4222-8222-000000000001"}"""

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

        // Step 3: Economy recovers -> retry SKIPS Collection completely and marks COMPLETED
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
            .body("profile.faction.code", equalTo("ember-order"))
            .body("grantedStarters", hasSize<Any>(1))
            .body("walletBalanceCoins", equalTo(0))

        val statsAfterComplete = getStubStats()
        assertEquals(collectionCallsBeforeFinal, statsAfterComplete["collectionCalls"])
        val collectionHeaders = statsAfterComplete["collectionHeaders"] as List<*>
        val economyHeaders = statsAfterComplete["economyHeaders"] as List<*>
        assertTrue(collectionHeaders.any { it.toString().contains("auth=true|key=$pendingOpId|corr=$corrId") })
        assertTrue(economyHeaders.any { it.toString().contains("auth=true|readScope=true|sub=$playerId|corr=$corrId") })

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

        // Step 6: New key after completion -> 409 GAME_ALREADY_INITIALIZED (US-06 Case 2 / US-07 Case 2)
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
    fun `initialization handles permanent Collection rejection concurrent in-flight lease and Economy scope rejection`() {
        // 1. Permanent Collection rejection (422 UNKNOWN_SPECIES) marks FAILED and allows fresh key retry
        val player1 = UUID.randomUUID()
        val token1 = TestJwtTokens.sign(subject = player1.toString())
        val badKey = "init-bad-${UUID.randomUUID()}"

        given()
            .header("Authorization", "Bearer $token1")
            .header("Idempotency-Key", badKey)
            .contentType(ContentType.JSON)
            .body("""{"starterSpeciesIds":["${StubUpstreamServerResource.UNKNOWN_SPECIES_ID}"]}""")
            .`when`().post("/api/v1/players/me/initialization")
            .then()
            .statusCode(422)
            .body("code", equalTo("UNKNOWN_SPECIES"))

        given()
            .header("Authorization", "Bearer $token1")
            .`when`().get("/api/v1/players/me/initialization")
            .then()
            .statusCode(200)
            .body("status", equalTo("FAILED"))
            .body("failureCode", equalTo("UNKNOWN_SPECIES"))
            .body("initialized", equalTo(false))

        // Fresh key with valid species succeeds
        given()
            .header("Authorization", "Bearer $token1")
            .header("Idempotency-Key", "init-good-${UUID.randomUUID()}")
            .contentType(ContentType.JSON)
            .body("""{"starterSpeciesIds":["${StubUpstreamServerResource.PYROKIT_SPECIES_ID}"]}""")
            .`when`().post("/api/v1/players/me/initialization")
            .then()
            .statusCode(201)
            .body("status", equalTo("COMPLETED"))

        // 2. Write-only token succeeds Collection (uses service client) then gets 403 INSUFFICIENT_SCOPE from Economy,
        // preserving STARTER_GRANTED so retry with full token completes seamlessly
        val player2 = UUID.randomUUID()
        val writeOnly2 = TestJwtTokens.sign(subject = player2.toString(), scope = "game:write")
        val fullToken2 = TestJwtTokens.sign(subject = player2.toString(), scope = "game:read game:write")
        val key2 = "init-scope-${UUID.randomUUID()}"
        val body2 = """{"starterSpeciesIds":["${StubUpstreamServerResource.PYROKIT_SPECIES_ID}"]}"""

        given()
            .header("Authorization", "Bearer $writeOnly2")
            .header("Idempotency-Key", key2)
            .contentType(ContentType.JSON)
            .body(body2)
            .`when`().post("/api/v1/players/me/initialization")
            .then()
            .statusCode(403)
            .body("code", equalTo("INSUFFICIENT_SCOPE"))

        given()
            .header("Authorization", "Bearer $fullToken2")
            .header("Idempotency-Key", key2)
            .contentType(ContentType.JSON)
            .body(body2)
            .`when`().post("/api/v1/players/me/initialization")
            .then()
            .statusCode(201)
            .body("status", equalTo("COMPLETED"))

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
    fun `US-28 friend search request lifecycle validation and strict participant ownership work end to end`() {
        val alice = UUID.randomUUID()
        val bob = UUID.randomUUID()
        val charlie = UUID.randomUUID()
        val tokenAlice = TestJwtTokens.sign(subject = alice.toString())
        val tokenBob = TestJwtTokens.sign(subject = bob.toString())
        val tokenCharlie = TestJwtTokens.sign(subject = charlie.toString())
        val suffix = UUID.randomUUID().toString().take(6)

        // Setup display names
        given().header("Authorization", "Bearer $tokenAlice").contentType(ContentType.JSON)
            .body("""{"displayName":"Alice_$suffix"}""").`when`().patch("/api/v1/players/me").then().statusCode(200)
        given().header("Authorization", "Bearer $tokenBob").contentType(ContentType.JSON)
            .body("""{"displayName":"Bob_$suffix"}""").`when`().patch("/api/v1/players/me").then().statusCode(200)
        given().header("Authorization", "Bearer $tokenCharlie").contentType(ContentType.JSON)
            .body("""{"displayName":"Charlie_$suffix"}""").`when`().patch("/api/v1/players/me").then().statusCode(200)

        // Case 1: Search finds Bob & Charlie, excludes Alice
        given()
            .header("Authorization", "Bearer $tokenAlice")
            .queryParam("query", suffix)
            .`when`().get("/api/v1/players/search")
            .then()
            .statusCode(200)
            .body("totalCount", equalTo(2))
            .body("players.player.playerId", hasItem(bob.toString()))
            .body("players.player.playerId", hasItem(charlie.toString()))

        // Case 7: Self-friend -> 422 CANNOT_FRIEND_SELF; unknown player -> 404 PLAYER_NOT_FOUND
        given()
            .header("Authorization", "Bearer $tokenAlice")
            .contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"$alice"}""")
            .`when`().post("/api/v1/friends/requests")
            .then()
            .statusCode(422)
            .body("code", equalTo("CANNOT_FRIEND_SELF"))

        given()
            .header("Authorization", "Bearer $tokenAlice")
            .contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"${UUID.randomUUID()}"}""")
            .`when`().post("/api/v1/friends/requests")
            .then()
            .statusCode(404)
            .body("code", equalTo("PLAYER_NOT_FOUND"))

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
            .extract().jsonPath().getString("friendshipId")

        // Duplicate same & reverse direction -> 409 FRIEND_REQUEST_ALREADY_EXISTS
        given().header("Authorization", "Bearer $tokenAlice").contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"$bob"}""").`when`().post("/api/v1/friends/requests")
            .then().statusCode(409).body("code", equalTo("FRIEND_REQUEST_ALREADY_EXISTS"))
        given().header("Authorization", "Bearer $tokenBob").contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"$alice"}""").`when`().post("/api/v1/friends/requests")
            .then().statusCode(409).body("code", equalTo("FRIEND_REQUEST_ALREADY_EXISTS"))

        // Case 5: Alice sees sentRequests, Bob sees receivedRequests, Charlie sees none
        given().header("Authorization", "Bearer $tokenAlice").`when`().get("/api/v1/friends")
            .then().statusCode(200)
            .body("sentRequests", hasSize<Any>(1))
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

        // Case 4: Bob declines -> deleted -> Alice can re-send; Alice cancels -> deleted -> Alice can re-send
        given().header("Authorization", "Bearer $tokenBob").`when`().post("/api/v1/friends/requests/$requestId1/decline")
            .then().statusCode(204)

        val requestId2 = given().header("Authorization", "Bearer $tokenAlice").contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"$bob"}""").`when`().post("/api/v1/friends/requests")
            .then().statusCode(201).extract().jsonPath().getString("friendshipId")
        given().header("Authorization", "Bearer $tokenAlice").`when`().delete("/api/v1/friends/requests/$requestId2")
            .then().statusCode(204)

        // Case 3: New request accepted by Bob -> mutual friendship
        val requestId3 = given().header("Authorization", "Bearer $tokenAlice").contentType(ContentType.JSON)
            .body("""{"targetPlayerId":"$bob"}""").`when`().post("/api/v1/friends/requests")
            .then().statusCode(201).extract().jsonPath().getString("friendshipId")

        given().header("Authorization", "Bearer $tokenBob").`when`().post("/api/v1/friends/requests/$requestId3/accept")
            .then().statusCode(200)
            .body("status", equalTo("ACCEPTED"))
            .body("acceptedAt", notNullValue())

        given().header("Authorization", "Bearer $tokenAlice").`when`().get("/api/v1/friends")
            .then().statusCode(200).body("friends", hasSize<Any>(1))
            .body("friends[0].otherPlayer.playerId", equalTo(bob.toString()))
        given().header("Authorization", "Bearer $tokenBob").`when`().get("/api/v1/friends")
            .then().statusCode(200).body("friends", hasSize<Any>(1))
            .body("friends[0].otherPlayer.playerId", equalTo(alice.toString()))

        // Case 7: Already friends -> 409 ALREADY_FRIENDS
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

        // Health & OpenAPI check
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
