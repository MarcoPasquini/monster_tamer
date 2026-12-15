package it.uni.monstertamer.economy

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import io.restassured.RestAssured.given
import it.uni.monstertamer.economy.application.exception.CollectionPurchaseRejectedException
import it.uni.monstertamer.economy.application.port.outbound.EconomyRepository
import it.uni.monstertamer.economy.domain.model.DailyBonusClaim
import it.uni.monstertamer.serviceauth.testing.KeycloakTestTokens
import jakarta.inject.Inject
import jakarta.transaction.Transactional
import org.hamcrest.CoreMatchers.equalTo
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@QuarkusTest
@TestProfile(EconomyPurchaseRecoveryTestProfile::class)
class EconomyOwnershipApiTest {
    @Inject
    lateinit var economyRepository: EconomyRepository

    @BeforeEach
    fun resetGateway() {
        RecoveryCollectionGatewayStub.reset()
    }

    @Test
    fun `heal purchase, upgrade quote, and upgrade purchase return 403 OWNERSHIP_VIOLATION for foreign monsters and 404 MONSTER_NOT_FOUND for missing monsters`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val token = KeycloakTestTokens.userToken(playerId = playerId, scope = "game:read game:write")
        grantCoins(playerId, 1_000)

        // Foreign monster -> 403 OWNERSHIP_VIOLATION on heal purchase, upgrade quote, and upgrade purchase
        RecoveryCollectionGatewayStub.prevalidateHealRejection =
            CollectionPurchaseRejectedException(403, "OWNERSHIP_VIOLATION")
        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType("application/json")
            .body("""{"ownedMonsterId":"$monsterId","potionTier":"BASE"}""")
            .`when`().post("/api/v1/economy/purchases/heal")
            .then()
            .statusCode(403)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("OWNERSHIP_VIOLATION"))

        RecoveryCollectionGatewayStub.prevalidateUpgradeRejection =
            CollectionPurchaseRejectedException(403, "OWNERSHIP_VIOLATION")
        given()
            .header("Authorization", "Bearer $token")
            .queryParam("ownedMonsterId", monsterId.toString())
            .`when`().get("/api/v1/economy/upgrades/quote")
            .then()
            .statusCode(403)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("OWNERSHIP_VIOLATION"))

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType("application/json")
            .body("""{"ownedMonsterId":"$monsterId","expectedSuccessfulUpgradeCount":0}""")
            .`when`().post("/api/v1/economy/purchases/upgrade")
            .then()
            .statusCode(403)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("OWNERSHIP_VIOLATION"))

        // Missing monster -> 404 MONSTER_NOT_FOUND on heal purchase, upgrade quote, and upgrade purchase
        RecoveryCollectionGatewayStub.prevalidateHealRejection =
            CollectionPurchaseRejectedException(404, "MONSTER_NOT_FOUND")
        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType("application/json")
            .body("""{"ownedMonsterId":"$monsterId","potionTier":"BASE"}""")
            .`when`().post("/api/v1/economy/purchases/heal")
            .then()
            .statusCode(404)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("MONSTER_NOT_FOUND"))

        RecoveryCollectionGatewayStub.prevalidateUpgradeRejection =
            CollectionPurchaseRejectedException(404, "MONSTER_NOT_FOUND")
        given()
            .header("Authorization", "Bearer $token")
            .queryParam("ownedMonsterId", monsterId.toString())
            .`when`().get("/api/v1/economy/upgrades/quote")
            .then()
            .statusCode(404)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("MONSTER_NOT_FOUND"))

        given()
            .header("Authorization", "Bearer $token")
            .header("Idempotency-Key", UUID.randomUUID().toString())
            .contentType("application/json")
            .body("""{"ownedMonsterId":"$monsterId","expectedSuccessfulUpgradeCount":0}""")
            .`when`().post("/api/v1/economy/purchases/upgrade")
            .then()
            .statusCode(404)
            .contentType("application/problem+json")
            .header("Cache-Control", equalTo("no-store"))
            .body("code", equalTo("MONSTER_NOT_FOUND"))
    }

    @Transactional
    fun grantCoins(playerId: UUID, amount: Long) {
        val now = Instant.parse("2026-12-12T12:00:00Z")
        economyRepository.createAndLockWallet(playerId, now)
        economyRepository.recordDailyBonusClaim(
            playerId = playerId,
            claim = DailyBonusClaim(UUID.randomUUID(), LocalDate.of(2026, 12, 12), 1, amount),
            idempotencyKey = "seed-${UUID.randomUUID()}",
            requestFingerprint = "seed",
            now = now,
        )
    }
}
