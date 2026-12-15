package it.uni.monstertamer.history

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import it.uni.monstertamer.history.application.usecase.RecordEncounterHistoryUseCase
import it.uni.monstertamer.history.domain.model.RewardSummary
import jakarta.inject.Inject
import org.hamcrest.CoreMatchers.containsString
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.notNullValue
import org.hamcrest.CoreMatchers.nullValue
import org.hamcrest.Matchers.hasSize
import org.junit.jupiter.api.Test
import java.time.Instant
import java.util.UUID

@QuarkusTest
@TestProfile(EncounterHistoryTestProfile::class)
class EncounterHistoryApiTest {
    @Inject
    lateinit var recordEncounterHistoryUseCase: RecordEncounterHistoryUseCase

    @Test
    fun `enforces JWT authentication issuer audience subject and game-read scope across all routes`() {
        val sampleEncounterId = UUID.randomUUID()
        val paths = listOf(
            "/api/v1/history/encounters",
            "/api/v1/history/encounters/$sampleEncounterId",
        )
        val invalidTokens = listOf(
            "not-a-jwt",
            TestJwtTokens.algNoneToken(),
            TestJwtTokens.signedToken(expiresAt = Instant.now().minusSeconds(60)),
            TestJwtTokens.signedToken(issuer = "https://untrusted.example"),
            TestJwtTokens.signedToken(audience = "other-service-internal"),
            TestJwtTokens.tamperedToken(),
            TestJwtTokens.signedToken(omitSubject = true),
            TestJwtTokens.signedToken(subjectOverride = "not-a-uuid"),
        )

        for (path in paths) {
            given().`when`().get(path).then().statusCode(401)
            for (badToken in invalidTokens) {
                given()
                    .header("Authorization", "Bearer $badToken")
                    .`when`().get(path)
                    .then()
                    .statusCode(401)
            }
        }

        // Token lacking game:read scope returns 403 INSUFFICIENT_SCOPE Problem Details
        val writeOnlyToken = TestJwtTokens.signedToken(scope = "game:write")
        for (path in paths) {
            given()
                .header("Authorization", "Bearer $writeOnlyToken")
                .header("X-Correlation-ID", "corr-scope-check")
                .`when`().get(path)
                .then()
                .statusCode(403)
                .contentType(containsString("application/problem+json"))
                .header("X-Correlation-ID", equalTo("corr-scope-check"))
                .header("WWW-Authenticate", containsString("insufficient_scope"))
                .body("status", equalTo(403))
                .body("code", equalTo("INSUFFICIENT_SCOPE"))
                .body("correlationId", equalTo("corr-scope-check"))
        }
    }

    @Test
    fun `lists player history in reverse chronological order with filtering pagination and strict ownership isolation`() {
        val playerA = UUID.randomUUID()
        val playerB = UUID.randomUUID()
        val tokenA = TestJwtTokens.signedToken(playerId = playerA, scope = "game:read")
        val tokenB = TestJwtTokens.signedToken(playerId = playerB, scope = "game:read")

        // Empty history for new player (US-25 Case 4)
        given()
            .header("Authorization", "Bearer $tokenA")
            .header("X-Correlation-ID", "corr-empty-hist")
            .`when`().get("/api/v1/history/encounters")
            .then()
            .statusCode(200)
            .header("X-Correlation-ID", equalTo("corr-empty-hist"))
            .header("Cache-Control", equalTo("no-store"))
            .body("entries", hasSize<Any>(0))
            .body("totalCount", equalTo(0))
            .body("limit", equalTo(20))
            .body("offset", equalTo(0))
            .body("hasMore", equalTo(false))

        val victoryOld = TestHistoryFixtures.victoryAcquiredCommand(
            playerId = playerA,
            completedAt = Instant.parse("2026-12-10T08:00:00Z"),
        )
        val defeatMid = TestHistoryFixtures.defeatCommand(
            playerId = playerA,
            completedAt = Instant.parse("2026-12-10T09:00:00Z"),
        )
        val flightNew = TestHistoryFixtures.flightCommand(
            playerId = playerA,
            completedAt = Instant.parse("2026-12-10T10:00:00Z"),
            withKnockdownPenalty = true,
        )
        val playerBVictory = TestHistoryFixtures.victoryDuplicateBonusCommand(
            playerId = playerB,
            completedAt = Instant.parse("2026-12-10T11:00:00Z"),
        )

        listOf(victoryOld, defeatMid, flightNew, playerBVictory).forEach {
            recordEncounterHistoryUseCase.execute(it)
        }

        // Reverse chronological list + spoofing ?playerId=playerB is ignored (derived strictly from JWT sub)
        given()
            .header("Authorization", "Bearer $tokenA")
            .queryParam("playerId", playerB.toString())
            .queryParam("limit", 2)
            .queryParam("offset", 0)
            .`when`().get("/api/v1/history/encounters")
            .then()
            .statusCode(200)
            .body("totalCount", equalTo(3))
            .body("limit", equalTo(2))
            .body("offset", equalTo(0))
            .body("hasMore", equalTo(true))
            .body("entries", hasSize<Any>(2))
            .body("entries[0].encounterId", equalTo(flightNew.encounterId.toString()))
            .body("entries[0].outcome", equalTo("FLIGHT"))
            .body("entries[0].team[0].remainingHp", equalTo(0))
            .body("entries[0].rewards.totalCoins", equalTo(0))
            .body("entries[0].rewards.walletTransactionId", nullValue())
            .body("entries[0].consequences.knockedDownMonsters", hasSize<Any>(1))
            .body("entries[1].encounterId", equalTo(defeatMid.encounterId.toString()))
            .body("entries[1].outcome", equalTo("DEFEAT"))
            .body("entries[1].consequences.lostMonsters", hasSize<Any>(1))

        // Second page returns oldest entry
        given()
            .header("Authorization", "Bearer $tokenA")
            .queryParam("limit", 2)
            .queryParam("offset", 2)
            .`when`().get("/api/v1/history/encounters")
            .then()
            .statusCode(200)
            .body("hasMore", equalTo(false))
            .body("entries", hasSize<Any>(1))
            .body("entries[0].encounterId", equalTo(victoryOld.encounterId.toString()))
            .body("entries[0].rewards.totalCoins", equalTo(120))
            .body("entries[0].consequences.acquisitionOutcome", equalTo("ACQUIRED"))
            .body("entries[0].consequences.acquiredMonster.speciesCode", equalTo("pyrokit"))

        // Outcome filter returns only FLIGHT entries
        given()
            .header("Authorization", "Bearer $tokenA")
            .queryParam("outcome", "FLIGHT")
            .`when`().get("/api/v1/history/encounters")
            .then()
            .statusCode(200)
            .body("totalCount", equalTo(1))
            .body("entries", hasSize<Any>(1))
            .body("entries[0].encounterId", equalTo(flightNew.encounterId.toString()))

        // Detail endpoint returns full immutable snapshots for owner (US-26 Cases 1 & 2)
        given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/history/encounters/${victoryOld.encounterId}")
            .then()
            .statusCode(200)
            .header("Cache-Control", equalTo("no-store"))
            .body("encounterId", equalTo(victoryOld.encounterId.toString()))
            .body("settlementId", equalTo(victoryOld.settlementId.toString()))
            .body("playerId", equalTo(playerA.toString()))
            .body("outcome", equalTo("VICTORY"))
            .body("totalTurns", equalTo(4))
            .body("opponent.speciesName", equalTo("Pyrokit"))
            .body("opponent.description", equalTo("An agile ember fox."))
            .body("opponent.abilities", hasSize<Any>(1))
            .body("team", hasSize<Any>(2))
            .body("team[0].abilities", hasSize<Any>(1))
            .body("rewards.totalCoins", equalTo(120))
            .body("rewards.baseCoins", equalTo(120))
            .body("rewards.duplicateBonusCoins", equalTo(0))
            .body("rewards.walletTransactionId", equalTo(victoryOld.rewards.walletTransactionId.toString()))
            .body("consequences.acquisitionOutcome", equalTo("ACQUIRED"))
            .body("consequences.acquiredMonster.currentHp", equalTo(35))
            .body("consequences.upgradedMonster", nullValue())

        // Cross-player detail access returns 403 OWNERSHIP_VIOLATION (US-05 Case 2, US-26 Case 3, workflows.md)
        given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/history/encounters/${playerBVictory.encounterId}")
            .then()
            .statusCode(403)
            .contentType(containsString("application/problem+json"))
            .body("status", equalTo(403))
            .body("code", equalTo("OWNERSHIP_VIOLATION"))
            .body("encounterId", nullValue())

        // Player B can read their own duplicate-bonus victory entry
        given()
            .header("Authorization", "Bearer $tokenB")
            .`when`().get("/api/v1/history/encounters/${playerBVictory.encounterId}")
            .then()
            .statusCode(200)
            .body("rewards.totalCoins", equalTo(175))
            .body("rewards.duplicateBonusCoins", equalTo(75))
            .body("rewards.walletTransactionId", equalTo(playerBVictory.rewards.walletTransactionId.toString()))
            .body("consequences.acquisitionOutcome", equalTo("DUPLICATE_BONUS_ELIGIBLE"))
            .body("consequences.duplicateSpeciesId", equalTo(TestHistoryFixtures.PYROKIT_SPECIES_ID.toString()))

        // Flight detail returns null walletTransactionId and penalized remainingHp == 0
        given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/history/encounters/${flightNew.encounterId}")
            .then()
            .statusCode(200)
            .body("outcome", equalTo("FLIGHT"))
            .body("rewards.totalCoins", equalTo(0))
            .body("rewards.walletTransactionId", nullValue())
            .body("team[0].remainingHp", equalTo(0))
            .body("consequences.knockedDownMonsters[0].currentHp", equalTo(0))

        // Upgraded monster + 64-bit Long coin rewards expose previousLevel and int64 values on list & detail endpoints
        val playerC = UUID.randomUUID()
        val tokenC = TestJwtTokens.signedToken(playerId = playerC, scope = "game:read")
        val largeUpgradeCmd = TestHistoryFixtures.victoryUpgradedCommand(
            playerId = playerC,
            completedAt = Instant.parse("2026-12-10T12:00:00Z"),
        ).let { base ->
            base.copy(
                rewards = RewardSummary(
                    totalCoins = 3_000_000_120L,
                    baseCoins = 3_000_000_120L,
                    duplicateBonusCoins = 0L,
                    walletTransactionId = base.rewards.walletTransactionId,
                ),
            )
        }
        recordEncounterHistoryUseCase.execute(largeUpgradeCmd)

        given()
            .header("Authorization", "Bearer $tokenC")
            .`when`().get("/api/v1/history/encounters")
            .then()
            .statusCode(200)
            .body("entries", hasSize<Any>(1))
            .body("entries[0].rewards.totalCoins", equalTo(3_000_000_120L))
            .body("entries[0].rewards.baseCoins", equalTo(3_000_000_120L))
            .body("entries[0].rewards.walletTransactionId", equalTo(largeUpgradeCmd.rewards.walletTransactionId.toString()))
            .body("entries[0].consequences.acquisitionOutcome", equalTo("UPGRADED"))
            .body("entries[0].consequences.upgradedMonster.level", equalTo(8))
            .body("entries[0].consequences.upgradedMonster.previousLevel", equalTo(5))

        given()
            .header("Authorization", "Bearer $tokenC")
            .`when`().get("/api/v1/history/encounters/${largeUpgradeCmd.encounterId}")
            .then()
            .statusCode(200)
            .body("rewards.totalCoins", equalTo(3_000_000_120L))
            .body("rewards.baseCoins", equalTo(3_000_000_120L))
            .body("rewards.walletTransactionId", equalTo(largeUpgradeCmd.rewards.walletTransactionId.toString()))
            .body("consequences.upgradedMonster.level", equalTo(8))
            .body("consequences.upgradedMonster.previousLevel", equalTo(5))

        // Unknown encounterId returns 404 HISTORY_ENTRY_NOT_FOUND
        given()
            .header("Authorization", "Bearer $tokenA")
            .`when`().get("/api/v1/history/encounters/${UUID.randomUUID()}")
            .then()
            .statusCode(404)
            .contentType(containsString("application/problem+json"))
            .body("status", equalTo(404))
            .body("code", equalTo("HISTORY_ENTRY_NOT_FOUND"))
    }

    @Test
    fun `returns RFC 9457 Problem Details for malformed parameters immutability violations and exposes observability`() {
        val token = TestJwtTokens.signedToken(scope = "game:read game:write")

        // Malformed encounterId UUID
        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/history/encounters/not-a-uuid")
            .then()
            .statusCode(400)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("VALIDATION_FAILED"))
            .body("fieldErrors.encounterId", notNullValue())

        // Invalid limit / offset / outcome query parameters
        given()
            .header("Authorization", "Bearer $token")
            .queryParam("limit", "0")
            .`when`().get("/api/v1/history/encounters")
            .then()
            .statusCode(400)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("VALIDATION_FAILED"))
            .body("fieldErrors.limit", notNullValue())

        given()
            .header("Authorization", "Bearer $token")
            .queryParam("limit", "101")
            .`when`().get("/api/v1/history/encounters")
            .then()
            .statusCode(400)
            .body("code", equalTo("VALIDATION_FAILED"))
            .body("fieldErrors.limit", notNullValue())

        given()
            .header("Authorization", "Bearer $token")
            .queryParam("limit", "abc")
            .`when`().get("/api/v1/history/encounters")
            .then()
            .statusCode(400)
            .body("code", equalTo("VALIDATION_FAILED"))
            .body("fieldErrors.limit", notNullValue())

        given()
            .header("Authorization", "Bearer $token")
            .queryParam("offset", "-1")
            .`when`().get("/api/v1/history/encounters")
            .then()
            .statusCode(400)
            .body("code", equalTo("VALIDATION_FAILED"))
            .body("fieldErrors.offset", notNullValue())

        given()
            .header("Authorization", "Bearer $token")
            .queryParam("outcome", "INVALID_STATE")
            .`when`().get("/api/v1/history/encounters")
            .then()
            .statusCode(400)
            .body("code", equalTo("VALIDATION_FAILED"))
            .body("fieldErrors.outcome", notNullValue())

        // Immutability: public mutations are disallowed (405 METHOD_NOT_ALLOWED Problem Details)
        given()
            .header("Authorization", "Bearer $token")
            .contentType("application/json")
            .body("""{"outcome":"VICTORY"}""")
            .`when`().post("/api/v1/history/encounters")
            .then()
            .statusCode(405)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("METHOD_NOT_ALLOWED"))

        given()
            .header("Authorization", "Bearer $token")
            .`when`().delete("/api/v1/history/encounters/${UUID.randomUUID()}")
            .then()
            .statusCode(405)
            .contentType(containsString("application/problem+json"))
            .body("code", equalTo("METHOD_NOT_ALLOWED"))

        // Health, OpenAPI, and Prometheus metrics endpoints are active
        given().`when`().get("/q/health/ready").then().statusCode(200)
        given().`when`().get("/q/openapi").then().statusCode(200)
            .body(containsString("/api/v1/history/encounters"))
        given().`when`().get("/q/metrics").then().statusCode(200)
    }
}
