package it.uni.monstertamer.economy

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import it.uni.monstertamer.economy.application.port.outbound.AcquisitionOutcome
import it.uni.monstertamer.economy.application.port.outbound.CollectionConsequenceResult
import it.uni.monstertamer.economy.application.port.outbound.EconomyRepository
import it.uni.monstertamer.economy.application.port.outbound.EncounterSettlementRepository
import it.uni.monstertamer.economy.application.usecase.IntakeEncounterSettlementUseCase
import it.uni.monstertamer.economy.domain.model.DailyBonusClaim
import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens
import jakarta.inject.Inject
import jakarta.transaction.Transactional
import org.hamcrest.CoreMatchers.equalTo
import org.hamcrest.CoreMatchers.nullValue
import org.hamcrest.Matchers.emptyOrNullString
import org.hamcrest.Matchers.hasSize
import org.hamcrest.Matchers.not
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@QuarkusTest
@TestProfile(EconomyTestProfile::class)
class EconomyApiTest {
    @Inject
    lateinit var economyRepository: EconomyRepository

    @Inject
    lateinit var intakeSettlement: IntakeEncounterSettlementUseCase

    @Inject
    lateinit var settlementRepository: EncounterSettlementRepository
    @Test
    fun `wallet starts at zero and daily bonus status previews today's and next day's reward`() {
        val playerId = UUID.randomUUID()
        val token = token(subject = playerId)

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/economy/wallet")
            .then()
            .statusCode(200)
            .header("Cache-Control", equalTo("no-store"))
            .body("balanceCoins", equalTo(0))

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/economy/daily-bonus")
            .then()
            .statusCode(200)
            .body("claimedToday", equalTo(false))
            .body("todayRewardCoins", equalTo(100))
            .body("nextDayRewardCoins", equalTo(125))
            .body("claimedDatesThisMonth", hasSize<Any>(0))

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/economy/wallet")
            .then()
            .statusCode(200)
            .header("Cache-Control", equalTo("no-store"))
            .body("balanceCoins", equalTo(0))
    }

    @Test
    fun `daily bonus credits once per game date and returns alreadyClaimed accurately across replays and duplicate keys`() {
        val playerId = UUID.randomUUID()
        val token = token(subject = playerId)
        val idempotencyKey = UUID.randomUUID().toString()
        val secondKey = UUID.randomUUID().toString()

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", idempotencyKey)
            .`when`().post("/api/v1/economy/daily-bonus/claim")
            .then()
            .statusCode(200)
            .body("coinsGranted", equalTo(100))
            .body("walletBalanceCoins", equalTo(100))
            .body("nextDayRewardCoins", equalTo(125))
            .body("alreadyClaimed", equalTo(false))

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", idempotencyKey)
            .`when`().post("/api/v1/economy/daily-bonus/claim")
            .then()
            .statusCode(200)
            .body("coinsGranted", equalTo(100))
            .body("walletBalanceCoins", equalTo(100))
            .body("alreadyClaimed", equalTo(false))

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", secondKey)
            .`when`().post("/api/v1/economy/daily-bonus/claim")
            .then()
            .statusCode(200)
            .body("coinsGranted", equalTo(100))
            .body("walletBalanceCoins", equalTo(100))
            .body("alreadyClaimed", equalTo(true))

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", secondKey)
            .`when`().post("/api/v1/economy/daily-bonus/claim")
            .then()
            .statusCode(200)
            .body("coinsGranted", equalTo(100))
            .body("walletBalanceCoins", equalTo(100))
            .body("alreadyClaimed", equalTo(true))

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/economy/wallet")
            .then()
            .statusCode(200)
            .body("balanceCoins", equalTo(100))

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/economy/daily-bonus")
            .then()
            .statusCode(200)
            .body("claimedToday", equalTo(true))
            .body("claimedDatesThisMonth", hasSize<Any>(1))
    }

    @Test
    fun `reusing an idempotency key from a previous game date returns 409 IDEMPOTENCY_KEY_REUSED`() {
        val playerId = UUID.randomUUID()
        val token = token(subject = playerId)
        val previousDate = LocalDate.of(2025, 1, 1)
        val previousKey = "previous-day-${UUID.randomUUID()}"
        seedPreviousDayClaim(playerId, previousDate, previousKey)

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", previousKey)
            .`when`().post("/api/v1/economy/daily-bonus/claim")
            .then()
            .statusCode(409)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("IDEMPOTENCY_KEY_REUSED"))
    }

    @Transactional
    fun seedPreviousDayClaim(playerId: UUID, gameDate: LocalDate, idempotencyKey: String) {
        val now = Instant.parse("2025-01-01T10:00:00Z")
        economyRepository.createAndLockWallet(playerId, now)
        economyRepository.recordDailyBonusClaim(
            playerId = playerId,
            claim = DailyBonusClaim(UUID.randomUUID(), gameDate, 1, 100L),
            idempotencyKey = idempotencyKey,
            requestFingerprint = "daily-bonus-claim-v1:$gameDate",
            now = now,
        )
    }

    @Test
    fun `economy endpoints require authentication and corresponding scope`() {
        given()
            .`when`().get("/api/v1/economy/wallet")
            .then()
            .statusCode(401)

        given()
            .header("Authorization", "Bearer ${token(scope = "game:write")}")
            .`when`().get("/api/v1/economy/wallet")
            .then()
            .statusCode(403)
            .body("code", equalTo("INSUFFICIENT_SCOPE"))
            .body("correlationId", not(emptyOrNullString()))

        given()
            .header("Authorization", "Bearer ${token(scope = "game:read")}")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .`when`().post("/api/v1/economy/daily-bonus/claim")
            .then()
            .statusCode(403)
            .body("code", equalTo("INSUFFICIENT_SCOPE"))
    }

    @Test
    fun `claim requires a valid idempotency key`() {
        val playerId = UUID.randomUUID()
        val token = token(subject = playerId)

        given()
            .header("Authorization", "Bearer $token")
            .`when`().post("/api/v1/economy/daily-bonus/claim")
            .then()
            .statusCode(400)
            .body("code", equalTo("INVALID_IDEMPOTENCY_KEY"))

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", "invalid key")
            .`when`().post("/api/v1/economy/daily-bonus/claim")
            .then()
            .statusCode(400)
            .body("code", equalTo("INVALID_IDEMPOTENCY_KEY"))
    }

    @Test
    fun `potion options expose the configured tiers and prices`() {
        val token = token()

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/economy/potions")
            .then()
            .statusCode(200)
            .body("size()", equalTo(3))
            .body("[0].tier", equalTo("BASE"))
            .body("[0].priceCoins", equalTo(100))
            .body("[0].healAmountHp", equalTo(25))
            .body("[1].tier", equalTo("PRO"))
            .body("[1].priceCoins", equalTo(200))
            .body("[1].healAmountHp", equalTo(50))
            .body("[2].tier", equalTo("ULTRA"))
            .body("[2].priceCoins", equalTo(375))
            .body("[2].healAmountHp", equalTo(100))
    }

    @Test
    fun `healing purchase rejects unknown potion tiers before starting a workflow`() {
        val token = token()

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType("application/json")
            .body("""{"ownedMonsterId":"${UUID.randomUUID()}","potionTier":"MEGA"}""")
            .`when`().post("/api/v1/economy/purchases/heal")
            .then()
            .statusCode(400)
            .body("code", equalTo("INVALID_POTION_TIER"))
    }

    @Test
    fun `upgrade quote requires an owned monster identifier`() {
        given()
            .header("Authorization", "Bearer ${token()}")
            .queryParam("ownedMonsterId", "not-a-uuid")
            .`when`().get("/api/v1/economy/upgrades/quote")
            .then()
            .statusCode(400)
            .body("code", equalTo("INVALID_UPGRADE_PURCHASE"))
    }

    @Test
    fun `upgrade purchase requires the quoted upgrade count and an idempotency key`() {
        val token = token()
        val monsterId = UUID.randomUUID()

        given()
            .header("Authorization", "Bearer $token")
            .contentType("application/json")
            .body("""{"ownedMonsterId":"$monsterId","expectedSuccessfulUpgradeCount":0}""")
            .`when`().post("/api/v1/economy/purchases/upgrade")
            .then()
            .statusCode(400)
            .body("code", equalTo("INVALID_IDEMPOTENCY_KEY"))

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType("application/json")
            .body("""{"ownedMonsterId":"$monsterId"}""")
            .`when`().post("/api/v1/economy/purchases/upgrade")
            .then()
            .statusCode(400)
            .body("code", equalTo("INVALID_UPGRADE_PURCHASE"))
    }

    @Test
    fun `malformed JSON, empty request body, and unknown routes return Problem Details`() {
        val token = token()

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType("application/json")
            .body("{not-valid-json")
            .`when`().post("/api/v1/economy/purchases/heal")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .body("code", equalTo("MALFORMED_REQUEST"))

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType("application/json")
            .body("")
            .`when`().post("/api/v1/economy/purchases/upgrade")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .body("code", equalTo("INVALID_UPGRADE_PURCHASE"))

        given()
            .header("Authorization", "Bearer $token")
            .`when`().get("/api/v1/economy/does-not-exist")
            .then()
            .statusCode(404)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("RESOURCE_NOT_FOUND"))
    }

    @Test
    fun `unknown or tampered JSON fields on purchase requests return 400 MALFORMED_REQUEST`() {
        val token = token()
        val monsterId = UUID.randomUUID()

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType("application/json")
            .body("""{"ownedMonsterId":"$monsterId","potionTier":"BASE","priceCoins":0}""")
            .`when`().post("/api/v1/economy/purchases/heal")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("MALFORMED_REQUEST"))

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType("application/json")
            .body("""{"ownedMonsterId":"$monsterId","expectedSuccessfulUpgradeCount":0,"level":99}""")
            .`when`().post("/api/v1/economy/purchases/upgrade")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("MALFORMED_REQUEST"))
    }

    @Test
    fun `settlement status endpoint exposes pending and completed states and enforces auth, validation, and ownership`() {
        val playerId = UUID.randomUUID()
        val otherPlayerId = UUID.randomUUID()
        val ownerToken = token(subject = playerId, scope = "game:read")
        val otherToken = token(subject = otherPlayerId, scope = "game:read")
        val writeOnlyToken = token(subject = playerId, scope = "game:write")

        val now = Instant.parse("2026-12-12T12:00:00Z")
        val settledTime = Instant.parse("2026-12-12T12:00:05Z")
        val command = SettlementTestFixtures.command(playerId = playerId, opponentMaxHp = 100, threshold = 1)
        val encounterId = command.encounterId
        val lostMonsterId = command.teamSnapshot.first().ownedMonsterId
        intakeSettlement.execute(command, "settlement-api-test-fingerprint", now)

        // Unauthenticated -> 401
        given()
            .`when`().get("/api/v1/economy/settlements/$encounterId")
            .then()
            .statusCode(401)

        // Missing game:read scope -> 403 INSUFFICIENT_SCOPE
        given()
            .header("Authorization", "Bearer $writeOnlyToken")
            .`when`().get("/api/v1/economy/settlements/$encounterId")
            .then()
            .statusCode(403)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("INSUFFICIENT_SCOPE"))

        // Invalid UUID -> 400 VALIDATION_FAILED
        given()
            .header("Authorization", "Bearer $ownerToken")
            .`when`().get("/api/v1/economy/settlements/not-a-uuid")
            .then()
            .statusCode(400)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("VALIDATION_FAILED"))
            .body("fieldErrors.encounterId", not(emptyOrNullString()))

        // Nonexistent settlement -> 404 SETTLEMENT_NOT_FOUND
        given()
            .header("Authorization", "Bearer $ownerToken")
            .`when`().get("/api/v1/economy/settlements/${UUID.randomUUID()}")
            .then()
            .statusCode(404)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("SETTLEMENT_NOT_FOUND"))

        // Another player -> 403 OWNERSHIP_VIOLATION
        given()
            .header("Authorization", "Bearer $otherToken")
            .`when`().get("/api/v1/economy/settlements/$encounterId")
            .then()
            .statusCode(403)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("OWNERSHIP_VIOLATION"))

        // Owner sees PENDING settlement with null rewards/consequences/settledAt
        val settlementId = given()
            .header("Authorization", "Bearer $ownerToken")
            .`when`().get("/api/v1/economy/settlements/$encounterId")
            .then()
            .statusCode(200)
            .header("Cache-Control", equalTo("no-store"))
            .body("encounterId", equalTo(encounterId.toString()))
            .body("status", equalTo("PENDING"))
            .body("outcome", equalTo("VICTORY"))
            .body("completedAt", equalTo("2026-12-12T10:00:00Z"))
            .body("settledAt", nullValue())
            .body("rewards", nullValue())
            .body("consequences", nullValue())
            .extract().path<String>("settlementId")

        // Advance settlement to COMPLETED with full consequences
        val acquiredId = UUID.randomUUID()
        val acquiredSpeciesId = command.opponentSnapshot.speciesId
        val consequence = CollectionConsequenceResult(
            operationId = UUID.randomUUID(),
            acquisitionOutcome = AcquisitionOutcome.ACQUIRED,
            rawPayloadJson = """
                {
                  "operationId": "${UUID.randomUUID()}",
                  "encounterId": "$encounterId",
                  "playerId": "$playerId",
                  "outcome": "VICTORY",
                  "acquisitionOutcome": "ACQUIRED",
                  "acquiredMonster": {
                    "id": "$acquiredId",
                    "speciesId": "$acquiredSpeciesId",
                    "speciesCode": "pyrokit",
                    "speciesName": "Pyrokit",
                    "elementType": "FIRE",
                    "imageUrl": "/pyrokit.svg",
                    "level": 1,
                    "currentHp": 25,
                    "maxHp": 100,
                    "attack": 26,
                    "speed": 24,
                    "status": "AVAILABLE"
                  },
                  "upgradedMonster": null,
                  "duplicateSpeciesId": null,
                  "lostMonsterIds": ["$lostMonsterId"],
                  "knockedDownMonsters": []
                }
            """.trimIndent(),
        )
        val applied = settlementRepository.recordCollectionApplied(
            settlementId = UUID.fromString(settlementId),
            consequence = consequence,
            baseRewardCoins = 125,
            duplicateBonusCoins = 0,
            now = settledTime,
        )
        settlementRepository.complete(applied, settledTime)

        // Owner sees COMPLETED settlement with settledAt, rewards, and parsed consequences
        given()
            .header("Authorization", "Bearer $ownerToken")
            .`when`().get("/api/v1/economy/settlements/$encounterId")
            .then()
            .statusCode(200)
            .header("Cache-Control", equalTo("no-store"))
            .body("encounterId", equalTo(encounterId.toString()))
            .body("settlementId", equalTo(settlementId))
            .body("status", equalTo("COMPLETED"))
            .body("outcome", equalTo("VICTORY"))
            .body("completedAt", equalTo("2026-12-12T10:00:00Z"))
            .body("settledAt", equalTo("2026-12-12T12:00:05Z"))
            .body("rewards.baseCoins", equalTo(125))
            .body("rewards.duplicateBonusCoins", equalTo(0))
            .body("rewards.totalCoins", equalTo(125))
            .body("rewards.walletTransactionId", not(emptyOrNullString()))
            .body("consequences.acquisitionOutcome", equalTo("ACQUIRED"))
            .body("consequences.acquiredMonster.ownedMonsterId", equalTo(acquiredId.toString()))
            .body("consequences.acquiredMonster.speciesCode", equalTo("pyrokit"))
            .body("consequences.upgradedMonster", nullValue())
            .body("consequences.duplicateSpeciesId", nullValue())
            .body("consequences.lostMonsterIds", hasSize<Any>(1))
            .body("consequences.lostMonsterIds[0]", equalTo(lostMonsterId.toString()))
            .body("consequences.lostMonsters", hasSize<Any>(1))
            .body("consequences.lostMonsters[0].speciesCode", equalTo("aquafin"))
            .body("consequences.knockedDownMonsters", hasSize<Any>(0))

        // Upgraded monster settlement exposes upgradedMonster.previousLevel and walletTransactionId
        val upgradedEncounterId = UUID.randomUUID()
        val upgradeCmd = SettlementTestFixtures.command(
            encounterId = upgradedEncounterId,
            playerId = playerId,
            opponentMaxHp = 100,
            threshold = 1,
            opponentLevel = 6,
        )
        intakeSettlement.execute(upgradeCmd, "upgrade-status-fp", now)
        val upgradeSettlementId = settlementRepository.findByEncounterId(upgradedEncounterId)!!.settlementId
        val upgradedId = UUID.randomUUID()
        val upgradeConsequence = CollectionConsequenceResult(
            operationId = UUID.randomUUID(),
            acquisitionOutcome = AcquisitionOutcome.UPGRADED,
            rawPayloadJson = """
                {
                  "operationId": "${UUID.randomUUID()}",
                  "encounterId": "$upgradedEncounterId",
                  "playerId": "$playerId",
                  "outcome": "VICTORY",
                  "acquisitionOutcome": "UPGRADED",
                  "acquiredMonster": null,
                  "upgradedMonster": {
                    "id": "$upgradedId",
                    "speciesId": "${upgradeCmd.opponentSnapshot.speciesId}",
                    "speciesCode": "pyrokit",
                    "speciesName": "Pyrokit",
                    "elementType": "FIRE",
                    "imageUrl": "/pyrokit.svg",
                    "level": 6,
                    "previousLevel": 3,
                    "currentHp": 120,
                    "maxHp": 150,
                    "attack": 40,
                    "speed": 36,
                    "status": "AVAILABLE"
                  },
                  "duplicateSpeciesId": null,
                  "lostMonsterIds": [],
                  "knockedDownMonsters": []
                }
            """.trimIndent(),
        )
        val upgradeApplied = settlementRepository.recordCollectionApplied(
            settlementId = upgradeSettlementId,
            consequence = upgradeConsequence,
            baseRewardCoins = 125L,
            duplicateBonusCoins = 0L,
            now = settledTime,
        )
        settlementRepository.complete(upgradeApplied, settledTime)

        given()
            .header("Authorization", "Bearer $ownerToken")
            .`when`().get("/api/v1/economy/settlements/$upgradedEncounterId")
            .then()
            .statusCode(200)
            .body("rewards.walletTransactionId", not(emptyOrNullString()))
            .body("consequences.acquisitionOutcome", equalTo("UPGRADED"))
            .body("consequences.upgradedMonster.ownedMonsterId", equalTo(upgradedId.toString()))
            .body("consequences.upgradedMonster.level", equalTo(6))
            .body("consequences.upgradedMonster.previousLevel", equalTo(3))
    }

    private fun token(
        subject: UUID = UUID.randomUUID(),
        issuer: String = KeycloakTestTokens.DEFAULT_ISSUER,
        audience: String = KeycloakTestTokens.DEFAULT_USER_AUDIENCE,
        scope: String = "game:read game:write",
    ): String = KeycloakTestTokens.userToken(
        playerId = subject,
        issuer = issuer,
        audience = audience,
        scope = scope,
    )
}
