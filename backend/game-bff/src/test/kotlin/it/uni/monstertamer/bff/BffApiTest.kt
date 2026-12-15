package it.uni.monstertamer.bff

import com.github.tomakehurst.wiremock.WireMockServer
import com.github.tomakehurst.wiremock.client.WireMock.aResponse
import com.github.tomakehurst.wiremock.client.WireMock.equalTo
import com.github.tomakehurst.wiremock.client.WireMock.get
import com.github.tomakehurst.wiremock.client.WireMock.getRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.post
import com.github.tomakehurst.wiremock.client.WireMock.postRequestedFor
import com.github.tomakehurst.wiremock.client.WireMock.urlEqualTo
import com.github.tomakehurst.wiremock.client.WireMock.urlPathEqualTo
import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens
import org.hamcrest.CoreMatchers.equalTo as hamcrestEqualTo
import org.hamcrest.Matchers.containsString
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.lessThan
import org.hamcrest.Matchers.nullValue
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

@QuarkusTest
@TestProfile(BffTestProfile::class)
class BffApiTest {
    private val playerId = UUID.fromString("11111111-1111-4111-8111-111111111111")
    private val monster1Id = UUID.fromString("22222222-2222-4222-8222-000000000001")
    private val monster2Id = UUID.fromString("22222222-2222-4222-8222-000000000002")
    private val species1Id = UUID.fromString("51111111-1111-4111-8111-000000000001")
    private val species2Id = UUID.fromString("51111111-1111-4111-8111-000000000003")
    private val teamId = UUID.fromString("33333333-3333-4333-8333-000000000001")
    private val encounterId = UUID.fromString("44444444-4444-4444-8444-000000000001")
    private val settlementId = UUID.fromString("66666666-6666-4666-8666-000000000001")

    private lateinit var wireMock: WireMockServer

    @BeforeEach
    fun resetWireMock() {
        wireMock = requireNotNull(WireMockUpstreamResource.instance) { "WireMockServer is not running" }
        wireMock.resetAll()
    }

    @Test
    fun `bootstrap nominal aggregates all services in parallel and propagates bearer token and correlation id`() {
        stubNominalInitializedDownstream(delayMs = 200)
        val token = KeycloakTestTokens.userToken(subject = playerId.toString())
        val correlationId = "bff-boot-nominal-1"

        val startNanos = System.nanoTime()
        given()
            .header("Authorization", "Bearer $token")
            .header("X-Correlation-ID", correlationId)
            .`when`().get("/api/v1/game/bootstrap")
            .then()
            .statusCode(200)
            .contentType("application/json")
            .header("Cache-Control", hamcrestEqualTo("no-store"))
            .header("X-Correlation-ID", hamcrestEqualTo(correlationId))
            .body("bootstrapState", hamcrestEqualTo("READY"))
            .body("onboardingRequired", hamcrestEqualTo(false))
            .body("profile.status", hamcrestEqualTo("AVAILABLE"))
            .body("profile.data.username", hamcrestEqualTo("ash"))
            .body("friends.status", hamcrestEqualTo("AVAILABLE"))
            .body("friends.data.friendsCount", hamcrestEqualTo(1))
            .body("friends.data.pendingReceivedCount", hamcrestEqualTo(1))
            .body("economy.walletStatus", hamcrestEqualTo("AVAILABLE"))
            .body("economy.coins", hamcrestEqualTo(350))
            .body("economy.dailyBonus.claimedToday", hamcrestEqualTo(false))
            .body("economy.potions", hasSize<Any>(3))
            .body("collection.status", hamcrestEqualTo("AVAILABLE"))
            .body("collection.upgradeQuotesStatus", hamcrestEqualTo("AVAILABLE"))
            .body("collection.monsters", hasSize<Any>(2))
            .body("collection.monsters[0].nextUpgradeQuote.priceCoins", hamcrestEqualTo(500))
            .body("collection.monsters[0].nextUpgradeQuote.affordable", hamcrestEqualTo(false))
            .body("collection.monsters[1].nextUpgradeQuote.ineligibilityReason", hamcrestEqualTo("MONSTER_KNOCKED_DOWN"))
            .body("team.data.valid", hamcrestEqualTo(false))
            .body("encounter.state", hamcrestEqualTo("IDLE"))
            .body("encounter.historyStatus", hamcrestEqualTo("AVAILABLE"))
            .body("encounter.recentHistory.entries", hasSize<Any>(1))
            .body("warnings", hasSize<Any>(0))
            .body("degradedServices", hasSize<Any>(0))

        val elapsedMs = (System.nanoTime() - startNanos) / 1_000_000L
        assertTrue(elapsedMs < 1_400L, "Expected parallel execution under 1400ms for 9x200ms stubs, got ${elapsedMs}ms")

        listOf(
            "/api/v1/players/me",
            "/api/v1/friends",
            "/api/v1/roster/monsters",
            "/api/v1/teams/current",
            "/api/v1/economy/wallet",
            "/api/v1/economy/daily-bonus",
            "/api/v1/economy/potions",
            "/api/v1/encounters/active",
        ).forEach { path ->
            wireMock.verify(
                getRequestedFor(urlEqualTo(path))
                    .withHeader("Authorization", equalTo("Bearer $token"))
                    .withHeader("X-Correlation-ID", equalTo(correlationId)),
            )
        }
        wireMock.verify(
            getRequestedFor(urlPathEqualTo("/api/v1/economy/upgrades/quote"))
                .withQueryParam("ownedMonsterId", equalTo(monster1Id.toString()))
                .withHeader("Authorization", equalTo("Bearer $token"))
                .withHeader("X-Correlation-ID", equalTo(correlationId)),
        )
    }

    @Test
    fun `bootstrap handles uninitialized player with downstream 404s and loads starter catalog`() {
        wireMock.stubFor(get("/api/v1/players/me").willReturn(jsonOk(profileJson(initialized = false, status = "NOT_STARTED"))))
        wireMock.stubFor(get("/api/v1/friends").willReturn(jsonError(404, "PLAYER_NOT_INITIALIZED", "Not initialized")))
        wireMock.stubFor(get("/api/v1/roster/monsters").willReturn(jsonError(404, "ROSTER_NOT_FOUND", "Not initialized")))
        wireMock.stubFor(get("/api/v1/teams/current").willReturn(jsonError(404, "TEAM_NOT_FOUND", "Not initialized")))
        wireMock.stubFor(get("/api/v1/economy/wallet").willReturn(jsonError(404, "WALLET_NOT_FOUND", "Not initialized")))
        wireMock.stubFor(get("/api/v1/economy/daily-bonus").willReturn(jsonError(404, "WALLET_NOT_FOUND", "Not initialized")))
        wireMock.stubFor(get("/api/v1/economy/potions").willReturn(jsonOk(potionsJson())))
        wireMock.stubFor(get("/api/v1/encounters/active").willReturn(jsonError(404, "ENCOUNTER_NOT_FOUND", "None")))
        wireMock.stubFor(get(urlPathEqualTo("/api/v1/history/encounters")).willReturn(jsonError(404, "HISTORY_NOT_FOUND", "None")))
        wireMock.stubFor(get("/api/v1/catalog/species").willReturn(jsonOk(catalogSpeciesJson())))

        val token = KeycloakTestTokens.userToken(subject = playerId.toString())
        given()
            .header("Authorization", "Bearer $token")
            .header("X-Correlation-ID", "bff-boot-uninit")
            .`when`().get("/api/v1/game/bootstrap")
            .then()
            .statusCode(200)
            .header("Cache-Control", hamcrestEqualTo("no-store"))
            .body("bootstrapState", hamcrestEqualTo("ONBOARDING_REQUIRED"))
            .body("onboardingRequired", hamcrestEqualTo(true))
            .body("onboarding.nextStep", hamcrestEqualTo("SELECT_STARTER"))
            .body("onboarding.starterCatalogStatus", hamcrestEqualTo("AVAILABLE"))
            .body("onboarding.availableStarters", hasSize<Any>(1))
            .body("collection.status", hamcrestEqualTo("NOT_INITIALIZED"))
            .body("economy.walletStatus", hamcrestEqualTo("NOT_INITIALIZED"))
            .body("encounter.state", hamcrestEqualTo("NOT_INITIALIZED"))
            .body("warnings", hasSize<Any>(0))
            .body("degradedServices", hasSize<Any>(0))

        wireMock.verify(
            getRequestedFor(urlEqualTo("/api/v1/catalog/species"))
                .withHeader("Authorization", equalTo("Bearer $token")),
        )
    }

    @Test
    fun `bootstrap degrades gracefully when encounter-history times out and keeps phase 2 token propagation`() {
        stubNominalInitializedDownstream(delayMs = 0)
        wireMock.stubFor(
            get(urlPathEqualTo("/api/v1/history/encounters"))
                .willReturn(jsonOk(historyJson()).withFixedDelay(1200)),
        )
        wireMock.stubFor(
            get("/api/v1/economy/settlements/$encounterId")
                .willReturn(jsonOk(settlementJson("PENDING"))),
        )

        val token = KeycloakTestTokens.userToken(subject = playerId.toString())
        given()
            .header("Authorization", "Bearer $token")
            .header("X-Correlation-ID", "bff-boot-degrade")
            .queryParam("pendingEncounterId", encounterId.toString())
            .`when`().get("/api/v1/game/bootstrap")
            .then()
            .statusCode(200)
            .body("bootstrapState", hamcrestEqualTo("SETTLEMENT_PENDING"))
            .body("encounter.state", hamcrestEqualTo("SETTLEMENT_PENDING"))
            .body("encounter.historyStatus", hamcrestEqualTo("UNAVAILABLE"))
            .body("encounter.recentHistory", nullValue())
            .body("encounter.pendingSettlement.status", hamcrestEqualTo("PENDING"))
            .body("collection.upgradeQuotesStatus", hamcrestEqualTo("AVAILABLE"))
            .body("collection.monsters[0].nextUpgradeQuote.priceCoins", hamcrestEqualTo(500))
            .body("degradedServices[0].service", hamcrestEqualTo("encounter-history"))
            .body("degradedServices[0].code", hamcrestEqualTo("UPSTREAM_TIMEOUT"))

        wireMock.verify(
            getRequestedFor(urlPathEqualTo("/api/v1/economy/upgrades/quote"))
                .withHeader("Authorization", equalTo("Bearer $token")),
        )
    }

    @Test
    fun `bootstrap rejects malformed pendingEncounterId and maps required upstream 503 502 and 504`() {
        val token = KeycloakTestTokens.userToken(subject = playerId.toString())

        given()
            .header("Authorization", "Bearer $token")
            .header("X-Correlation-ID", "bff-bad-pending")
            .queryParam("pendingEncounterId", "not-a-uuid")
            .`when`().get("/api/v1/game/bootstrap")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .body("code", hamcrestEqualTo("VALIDATION_FAILED"))
            .body("correlationId", hamcrestEqualTo("bff-bad-pending"))

        stubNominalInitializedDownstream(delayMs = 0)
        wireMock.stubFor(get("/api/v1/economy/wallet").willReturn(jsonError(503, "WALLET_DOWN", "Down")))
        given()
            .header("Authorization", "Bearer $token")
            .header("X-Correlation-ID", "bff-req-503")
            .`when`().get("/api/v1/game/bootstrap")
            .then()
            .statusCode(503)
            .contentType("application/problem+json")
            .body("code", hamcrestEqualTo("UPSTREAM_UNAVAILABLE"))
            .body("correlationId", hamcrestEqualTo("bff-req-503"))

        wireMock.stubFor(get("/api/v1/economy/wallet").willReturn(aResponse().withStatus(200).withBody("{broken-json")))
        given()
            .header("Authorization", "Bearer $token")
            .header("X-Correlation-ID", "bff-req-502")
            .`when`().get("/api/v1/game/bootstrap")
            .then()
            .statusCode(502)
            .contentType("application/problem+json")
            .body("code", hamcrestEqualTo("UPSTREAM_BAD_GATEWAY"))
            .body("correlationId", hamcrestEqualTo("bff-req-502"))

        wireMock.stubFor(get("/api/v1/economy/wallet").willReturn(jsonOk(walletJson(350)).withFixedDelay(1200)))
        given()
            .header("Authorization", "Bearer $token")
            .header("X-Correlation-ID", "bff-req-504")
            .`when`().get("/api/v1/game/bootstrap")
            .then()
            .statusCode(504)
            .contentType("application/problem+json")
            .body("code", hamcrestEqualTo("UPSTREAM_TIMEOUT"))
            .body("correlationId", hamcrestEqualTo("bff-req-504"))
    }

    @Test
    fun `preparation nominal returns monsters potions quotes team and locked opponent preview`() {
        stubNominalPreparationDownstream()
        val token = KeycloakTestTokens.userToken(subject = playerId.toString())
        val corrId = "bff-prep-nominal"

        given()
            .header("Authorization", "Bearer $token")
            .header("X-Correlation-ID", corrId)
            .`when`().get("/api/v1/game/preparation")
            .then()
            .statusCode(200)
            .contentType("application/json")
            .header("Cache-Control", hamcrestEqualTo("no-store"))
            .header("X-Correlation-ID", hamcrestEqualTo(corrId))
            .body("readiness", hamcrestEqualTo("READY_FOR_ENCOUNTER"))
            .body("economy.coins", hamcrestEqualTo(350))
            .body("collection.monsters", hasSize<Any>(2))
            .body("collection.monsters[0].healEligible", hamcrestEqualTo(true))
            .body("collection.monsters[0].applicablePotions", hasSize<Any>(3))
            .body("collection.monsters[0].applicablePotions[0].affordable", hamcrestEqualTo(true))
            .body("collection.monsters[0].applicablePotions[2].affordable", hamcrestEqualTo(false))
            .body("collection.monsters[1].healEligible", hamcrestEqualTo(true))
            .body("collection.monsters[1].monster.status", hamcrestEqualTo("KNOCKED_DOWN"))
            .body("encounterPreview.status", hamcrestEqualTo("AVAILABLE"))
            .body("encounterPreview.data.options[0].threshold", hamcrestEqualTo(1))

        wireMock.verify(
            postRequestedFor(urlEqualTo("/api/v1/encounters/options"))
                .withHeader("Authorization", equalTo("Bearer $token"))
                .withHeader("X-Correlation-ID", equalTo(corrId)),
        )
    }

    @Test
    fun `preparation handles 422 invalid team 409 active encounter and degraded preview gracefully`() {
        stubNominalPreparationDownstream()
        val token = KeycloakTestTokens.userToken(subject = playerId.toString())

        wireMock.stubFor(get("/api/v1/teams/current").willReturn(jsonOk(teamJson(valid = false))))
        wireMock.stubFor(
            post("/api/v1/encounters/options")
                .willReturn(jsonError(422, "TEAM_MONSTER_INELIGIBLE", "Team contains knocked-down monster")),
        )
        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/game/preparation")
            .then()
            .statusCode(200)
            .body("readiness", hamcrestEqualTo("TEAM_INVALID"))
            .body("encounterPreview.status", hamcrestEqualTo("BLOCKED_INVALID_TEAM"))
            .body("encounterPreview.blockedCode", hamcrestEqualTo("TEAM_MONSTER_INELIGIBLE"))
            .body("degradedServices", hasSize<Any>(0))

        wireMock.stubFor(get("/api/v1/teams/current").willReturn(jsonOk(teamJson(valid = true))))
        wireMock.stubFor(get("/api/v1/encounters/active").willReturn(jsonOk(activeEncounterJson(active = true))))
        wireMock.stubFor(
            post("/api/v1/encounters/options")
                .willReturn(jsonError(409, "ACTIVE_ENCOUNTER_EXISTS", "Active encounter already exists")),
        )
        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/game/preparation")
            .then()
            .statusCode(200)
            .body("readiness", hamcrestEqualTo("ACTIVE_ENCOUNTER_IN_PROGRESS"))
            .body("activeEncounter.active", hamcrestEqualTo(true))
            .body("encounterPreview.status", hamcrestEqualTo("BLOCKED_ACTIVE_ENCOUNTER"))

        wireMock.stubFor(get("/api/v1/encounters/active").willReturn(jsonOk(activeEncounterJson(active = false))))
        wireMock.stubFor(
            post("/api/v1/encounters/options")
                .willReturn(jsonError(503, "CATALOG_UNAVAILABLE", "Encounter options unavailable")),
        )
        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/game/preparation")
            .then()
            .statusCode(200)
            .body("readiness", hamcrestEqualTo("PREVIEW_UNAVAILABLE"))
            .body("encounterPreview.status", hamcrestEqualTo("UNAVAILABLE"))
            .body("degradedServices[0].service", hamcrestEqualTo("encounter"))
    }

    @Test
    fun `propagates downstream 401 and 403 even from optional services`() {
        stubNominalInitializedDownstream(delayMs = 0)
        val token = KeycloakTestTokens.userToken(subject = playerId.toString())

        wireMock.stubFor(
            get(urlPathEqualTo("/api/v1/history/encounters"))
                .willReturn(jsonError(401, "UNAUTHORIZED", "Token expired downstream")),
        )
        given()
            .header("Authorization", "Bearer $token")
            .header("X-Correlation-ID", "bff-prop-401")
            .`when`().get("/api/v1/game/bootstrap")
            .then()
            .statusCode(401)
            .contentType("application/problem+json")
            .body("code", hamcrestEqualTo("UNAUTHORIZED"))
            .body("correlationId", hamcrestEqualTo("bff-prop-401"))

        wireMock.stubFor(
            get(urlPathEqualTo("/api/v1/history/encounters"))
                .willReturn(jsonError(403, "OWNERSHIP_VIOLATION", "Forbidden downstream")),
        )
        given()
            .header("Authorization", "Bearer $token")
            .header("X-Correlation-ID", "bff-prop-403")
            .`when`().get("/api/v1/game/bootstrap")
            .then()
            .statusCode(403)
            .contentType("application/problem+json")
            .body("code", hamcrestEqualTo("OWNERSHIP_VIOLATION"))
            .body("correlationId", hamcrestEqualTo("bff-prop-403"))
    }

    @Test
    fun `public api fallback and auth scope method rules behave consistently`() {
        given()
            .header("X-Correlation-ID", "bff-test-correlation")
            .`when`().get("/api/v1/not-a-service")
            .then()
            .statusCode(404)
            .contentType("application/problem+json")
            .header("Cache-Control", hamcrestEqualTo("no-store"))
            .body("code", hamcrestEqualTo("RESOURCE_NOT_FOUND"))
            .body("correlationId", hamcrestEqualTo("bff-test-correlation"))
            .header("X-Correlation-ID", hamcrestEqualTo("bff-test-correlation"))

        given().`when`().get("/api/v1/game/bootstrap").then().statusCode(401)
        given().`when`().get("/api/v1/game/preparation").then().statusCode(401)
        given().header("Authorization", "Bearer not-a-jwt")
            .`when`().get("/api/v1/game/bootstrap").then().statusCode(401)

        val invalidTokens = listOf(
            KeycloakTestTokens.userToken(expiresAt = Instant.now().minusSeconds(60)),
            KeycloakTestTokens.userToken(issuer = "https://attacker.test"),
            KeycloakTestTokens.userToken(audience = "another-api"),
            KeycloakTestTokens.tamperedToken(),
            KeycloakTestTokens.algNoneToken(),
        )
        invalidTokens.forEach {
            given().header("Authorization", "Bearer $it")
                .`when`().get("/api/v1/game/bootstrap").then().statusCode(401)
        }

        given().header("Authorization", "Bearer ${KeycloakTestTokens.userToken(scope = "game:write")}")
            .`when`().get("/api/v1/game/bootstrap")
            .then()
            .statusCode(403)
            .body("code", hamcrestEqualTo("INSUFFICIENT_SCOPE"))

        val validToken = KeycloakTestTokens.userToken(subject = playerId.toString())
        given()
            .header("Authorization", "Bearer $validToken")
            .header("X-Correlation-ID", "bff-404-unknown")
            .`when`().get("/api/v1/game/unknown-route")
            .then()
            .statusCode(404)
            .contentType("application/problem+json")
            .body("code", hamcrestEqualTo("RESOURCE_NOT_FOUND"))

        for (method in listOf("POST", "PUT", "PATCH", "DELETE")) {
            for (path in listOf("/api/v1/game/bootstrap", "/api/v1/game/preparation", "/api/v1/game/unknown")) {
                val corr = "bff-405-$method-${path.substringAfterLast('/')}"
                given()
                    .header("Authorization", "Bearer $validToken")
                    .header("X-Correlation-ID", corr)
                    .request(method, path)
                    .then()
                    .statusCode(405)
                    .contentType("application/problem+json")
                    .header("Cache-Control", hamcrestEqualTo("no-store"))
                    .header("X-Correlation-ID", hamcrestEqualTo(corr))
                    .body("status", hamcrestEqualTo(405))
                    .body("code", hamcrestEqualTo("METHOD_NOT_ALLOWED"))
                    .body("correlationId", hamcrestEqualTo(corr))
            }
            given()
                .header("X-Correlation-ID", "bff-405-fb-$method")
                .request(method, "/api/unknown")
                .then()
                .statusCode(405)
                .contentType("application/problem+json")
                .body("code", hamcrestEqualTo("METHOD_NOT_ALLOWED"))
        }
    }

    @Test
    fun `openapi exposes bootstrap and preparation endpoints`() {
        given()
            .accept("application/yaml")
            .`when`().get("/q/openapi")
            .then()
            .statusCode(200)
            .body(containsString("https://localhost:8443"))
            .body(containsString("ProblemDetails"))
            .body(containsString("bearerAuth"))
            .body(containsString("/api/v1/game/bootstrap"))
            .body(containsString("/api/v1/game/preparation"))
            .body(containsString("GameBootstrapResponse"))
            .body(containsString("GamePreparationResponse"))
            .time(lessThan(5_000L))
    }

    private fun stubNominalInitializedDownstream(delayMs: Int) {
        wireMock.stubFor(get("/api/v1/players/me").willReturn(jsonOk(profileJson(initialized = true, status = "COMPLETED"), delayMs)))
        wireMock.stubFor(get("/api/v1/friends").willReturn(jsonOk(friendsJson(), delayMs)))
        wireMock.stubFor(get("/api/v1/roster/monsters").willReturn(jsonOk(rosterJson(), delayMs)))
        wireMock.stubFor(get("/api/v1/teams/current").willReturn(jsonOk(teamJson(valid = false), delayMs)))
        wireMock.stubFor(get("/api/v1/economy/wallet").willReturn(jsonOk(walletJson(350), delayMs)))
        wireMock.stubFor(get("/api/v1/economy/daily-bonus").willReturn(jsonOk(dailyBonusJson(), delayMs)))
        wireMock.stubFor(get("/api/v1/economy/potions").willReturn(jsonOk(potionsJson(), delayMs)))
        wireMock.stubFor(get("/api/v1/encounters/active").willReturn(jsonOk(activeEncounterJson(active = false), delayMs)))
        wireMock.stubFor(get(urlPathEqualTo("/api/v1/history/encounters")).willReturn(jsonOk(historyJson(), delayMs)))
        wireMock.stubFor(
            get(urlPathEqualTo("/api/v1/economy/upgrades/quote"))
                .willReturn(jsonOk(upgradeQuoteJson(monster1Id, 3, 500L), delayMs)),
        )
    }

    private fun stubNominalPreparationDownstream() {
        wireMock.stubFor(get("/api/v1/roster/monsters").willReturn(jsonOk(rosterJson())))
        wireMock.stubFor(get("/api/v1/teams/current").willReturn(jsonOk(teamJson(valid = true))))
        wireMock.stubFor(get("/api/v1/economy/wallet").willReturn(jsonOk(walletJson(350))))
        wireMock.stubFor(get("/api/v1/economy/potions").willReturn(jsonOk(potionsJson())))
        wireMock.stubFor(get("/api/v1/encounters/active").willReturn(jsonOk(activeEncounterJson(active = false))))
        wireMock.stubFor(post("/api/v1/encounters/options").willReturn(jsonOk(encounterOptionsJson())))
        wireMock.stubFor(
            get(urlPathEqualTo("/api/v1/economy/upgrades/quote"))
                .willReturn(jsonOk(upgradeQuoteJson(monster1Id, 3, 500L))),
        )
    }

    private fun jsonOk(body: String, delayMs: Int = 0) = aResponse()
        .withStatus(200)
        .withHeader("Content-Type", "application/json")
        .withBody(body)
        .apply {
            if (delayMs > 0) {
                withFixedDelay(delayMs)
            }
        }

    private fun jsonError(status: Int, code: String, detail: String) = aResponse()
        .withStatus(status)
        .withHeader("Content-Type", "application/problem+json")
        .withBody("""{"type":"https://monster-tamer.example/problems/${code.lowercase()}","title":"Error","status":$status,"detail":"$detail","instance":"/","code":"$code","correlationId":"downstream"}""")

    private fun profileJson(initialized: Boolean, status: String) = """
        {
          "playerId":"$playerId",
          "username":"ash",
          "displayName":"Ash",
          "avatar":null,
          "timezone":"UTC",
          "initialized":$initialized,
          "initializationStatus":"$status",
          "initializedAt":${if (initialized) "\"2026-12-15T10:00:00Z\"" else "null"},
          "version":1,
          "createdAt":"2026-12-15T09:00:00Z",
          "updatedAt":"2026-12-15T10:00:00Z"
        }
    """.trimIndent()

    private fun friendsJson() = """
        {
          "friends":[
            {
              "friendshipId":"77777777-7777-4777-8777-000000000001",
              "status":"ACCEPTED",
              "requesterId":"$playerId",
              "addresseeId":"88888888-8888-4888-8888-000000000001",
              "otherPlayer":{"playerId":"88888888-8888-4888-8888-000000000001","username":"misty","displayName":"Misty","avatar":null},
              "createdAt":"2026-12-15T09:00:00Z",
              "updatedAt":"2026-12-15T09:05:00Z",
              "acceptedAt":"2026-12-15T09:05:00Z"
            }
          ],
          "receivedRequests":[
            {
              "friendshipId":"77777777-7777-4777-8777-000000000002",
              "status":"PENDING",
              "requesterId":"88888888-8888-4888-8888-000000000002",
              "addresseeId":"$playerId",
              "otherPlayer":{"playerId":"88888888-8888-4888-8888-000000000002","username":"brock","displayName":"Brock","avatar":null},
              "createdAt":"2026-12-15T09:10:00Z",
              "updatedAt":"2026-12-15T09:10:00Z",
              "acceptedAt":null
            }
          ],
          "sentRequests":[]
        }
    """.trimIndent()

    private fun catalogSpeciesJson() = """
        {
          "species":[
            {
              "id":"$species1Id",
              "code":"pyrokit",
              "name":"Pyrokit",
              "type":"FIRE",
              "description":"Ember fox.",
              "imageUrl":"https://localhost:8443/api/v1/catalog/assets/species/pyrokit.svg",
              "asciiArtUrl":"https://localhost:8443/api/v1/catalog/assets/species/pyrokit.ascii.v1.json",
              "baseStats":{"hp":95,"attack":26,"speed":24},
              "abilities":[]
            }
          ]
        }
    """.trimIndent()

    private fun rosterJson() = """
        {
          "monsters":[
            {
              "id":"$monster1Id",
              "playerId":"$playerId",
              "speciesId":"$species1Id",
              "speciesCode":"pyrokit",
              "speciesName":"Pyrokit",
              "elementType":"FIRE",
              "imageUrl":"https://localhost:8443/api/v1/catalog/assets/species/pyrokit.svg",
              "level":3,
              "currentHp":70,
              "maxHp":100,
              "attack":30,
              "speed":25,
              "status":"AVAILABLE",
              "inTeam":true,
              "teamSlotPosition":1,
              "abilities":[],
              "acquiredAt":"2026-12-15T09:00:00Z",
              "updatedAt":"2026-12-15T09:00:00Z"
            },
            {
              "id":"$monster2Id",
              "playerId":"$playerId",
              "speciesId":"$species2Id",
              "speciesCode":"aquafin",
              "speciesName":"Aquafin",
              "elementType":"WATER",
              "imageUrl":"https://localhost:8443/api/v1/catalog/assets/species/aquafin.svg",
              "level":2,
              "currentHp":0,
              "maxHp":95,
              "attack":24,
              "speed":22,
              "status":"KNOCKED_DOWN",
              "inTeam":false,
              "teamSlotPosition":null,
              "abilities":[],
              "acquiredAt":"2026-12-15T09:00:00Z",
              "updatedAt":"2026-12-15T09:00:00Z"
            }
          ],
          "totalCount":2,
          "availableCount":1,
          "knockedDownCount":1
        }
    """.trimIndent()

    private fun teamJson(valid: Boolean) = """
        {
          "teamId":"$teamId",
          "playerId":"$playerId",
          "version":2,
          "valid":$valid,
          "validationErrors":${if (valid) "[]" else "[\"TEAM_MONSTER_INELIGIBLE\"]"},
          "slots":[
            {
              "slotPosition":1,
              "monster":{
                "id":"$monster1Id",
                "playerId":"$playerId",
                "speciesId":"$species1Id",
                "speciesCode":"pyrokit",
                "speciesName":"Pyrokit",
                "elementType":"FIRE",
                "imageUrl":"https://localhost:8443/api/v1/catalog/assets/species/pyrokit.svg",
                "level":3,
                "currentHp":70,
                "maxHp":100,
                "attack":30,
                "speed":25,
                "status":"AVAILABLE",
                "inTeam":true,
                "teamSlotPosition":1,
                "abilities":[],
                "acquiredAt":"2026-12-15T09:00:00Z",
                "updatedAt":"2026-12-15T09:00:00Z"
              }
            }
          ],
          "updatedAt":"2026-12-15T09:00:00Z"
        }
    """.trimIndent()

    private fun walletJson(coins: Long) = """{"balanceCoins":$coins}"""

    private fun dailyBonusJson() = """
        {
          "gameDate":"2026-12-15",
          "walletBalanceCoins":350,
          "claimedToday":false,
          "streakDaysIfClaimedToday":1,
          "todayRewardCoins":100,
          "nextGameDate":"2026-12-16",
          "nextDayRewardCoins":125,
          "claimedDatesThisMonth":["2026-12-14"]
        }
    """.trimIndent()

    private fun potionsJson() = """
        [
          {"tier":"BASE","priceCoins":100,"healAmountHp":25},
          {"tier":"PRO","priceCoins":200,"healAmountHp":50},
          {"tier":"ULTRA","priceCoins":375,"healAmountHp":100}
        ]
    """.trimIndent()

    private fun upgradeQuoteJson(id: UUID, level: Int, price: Long) = """
        {
          "ownedMonsterId":"$id",
          "currentLevel":$level,
          "priceCoins":$price,
          "successfulUpgradeCount":0,
          "pricingRuleVersion":"v1"
        }
    """.trimIndent()

    private fun activeEncounterJson(active: Boolean): String = if (!active) {
        """{"active":false,"encounter":null}"""
    } else {
        """
        {
          "active":true,
          "encounter":{
            "encounterId":"$encounterId",
            "playerId":"$playerId",
            "optionGenerationId":"99999999-9999-4999-8999-000000000001",
            "status":"ACTIVE",
            "phase":"AWAITING_ACTION",
            "version":1,
            "turnNumber":1,
            "threshold":1,
            "activeMonsterId":"$monster1Id",
            "flightPenaltyMonsterId":null,
            "teamMonsters":[],
            "opponent":{
              "speciesId":"$species2Id",
              "speciesCode":"aquafin",
              "speciesName":"Aquafin",
              "elementType":"WATER",
              "description":"Wild otter",
              "imageUrl":"https://localhost:8443/api/v1/catalog/assets/species/aquafin.svg",
              "level":4,
              "threshold":1,
              "currentHp":100,
              "maxHp":100,
              "attack":28,
              "speed":24,
              "alive":true,
              "abilities":[]
            },
            "lastTurnSummary":null,
            "immediateResult":null,
            "startedAt":"2026-12-15T10:00:00Z",
            "updatedAt":"2026-12-15T10:00:00Z",
            "completedAt":null
          }
        }
        """.trimIndent()
    }

    private fun encounterOptionsJson() = """
        {
          "optionGenerationId":"99999999-9999-4999-8999-000000000001",
          "playerId":"$playerId",
          "teamVersion":2,
          "teamHarmonicLevel":3,
          "options":[
            {
              "speciesId":"$species2Id",
              "speciesCode":"aquafin",
              "speciesName":"Aquafin",
              "elementType":"WATER",
              "description":"Wild otter",
              "imageUrl":"https://localhost:8443/api/v1/catalog/assets/species/aquafin.svg",
              "level":4,
              "threshold":1,
              "maxHp":110,
              "attack":28,
              "speed":24,
              "abilities":[]
            }
          ],
          "createdAt":"2026-12-15T10:00:00Z",
          "updatedAt":"2026-12-15T10:00:00Z"
        }
    """.trimIndent()

    private fun settlementJson(status: String) = """
        {
          "encounterId":"$encounterId",
          "settlementId":"$settlementId",
          "status":"$status",
          "outcome":"VICTORY",
          "completedAt":"2026-12-15T10:00:00Z",
          "settledAt":null,
          "rewards":null,
          "consequences":null
        }
    """.trimIndent()

    private fun historyJson() = """
        {
          "entries":[
            {
              "historyId":"aaaaaaa1-aaaa-4aaa-8aaa-000000000001",
              "encounterId":"$encounterId",
              "settlementId":"$settlementId",
              "playerId":"$playerId",
              "outcome":"VICTORY",
              "completedAt":"2026-12-15T09:50:00Z",
              "settledAt":"2026-12-15T09:50:05Z",
              "recordedAt":"2026-12-15T09:50:06Z",
              "totalTurns":3,
              "threshold":1,
              "opponent":{
                "speciesId":"$species2Id",
                "speciesCode":"aquafin",
                "speciesName":"Aquafin",
                "elementType":"WATER",
                "imageUrl":"https://localhost:8443/api/v1/catalog/assets/species/aquafin.svg",
                "level":3,
                "threshold":1
              },
              "team":[],
              "rewards":{"totalCoins":150,"baseCoins":150,"duplicateBonusCoins":0,"walletTransactionId":"bbbbbbb1-bbbb-4bbb-8bbb-000000000001"},
              "consequences":{"acquisitionOutcome":"NONE","acquiredMonster":null,"upgradedMonster":null,"duplicateSpeciesId":null,"lostMonsters":[],"knockedDownMonsters":[]}
            }
          ],
          "totalCount":1,
          "limit":5,
          "offset":0,
          "hasMore":false
        }
    """.trimIndent()
}
