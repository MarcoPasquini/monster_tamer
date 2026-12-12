package it.uni.monstertamer.economy

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import it.uni.monstertamer.economy.application.exception.HealPurchaseRetryableException
import it.uni.monstertamer.economy.application.exception.UpgradePurchaseRetryableException
import it.uni.monstertamer.economy.application.port.outbound.EconomyRepository
import it.uni.monstertamer.economy.application.port.outbound.RecoverablePurchaseType
import it.uni.monstertamer.economy.application.usecase.HealOwnedMonsterUseCase
import it.uni.monstertamer.economy.application.usecase.PurchaseLevelUpgradeUseCase
import it.uni.monstertamer.economy.application.usecase.RecoverPurchasesUseCase
import it.uni.monstertamer.economy.domain.model.DailyBonusClaim
import jakarta.inject.Inject
import jakarta.persistence.EntityManager
import jakarta.transaction.Transactional
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

class EconomyPurchaseRecoveryTestProfile : EconomyTestProfile() {
    override fun getConfigOverrides(): Map<String, String> = super.getConfigOverrides() + mapOf(
        "quarkus.arc.selected-alternatives" to RecoveryCollectionGatewayStub::class.java.name,
    )
}

@QuarkusTest
@TestProfile(EconomyPurchaseRecoveryTestProfile::class)
class EconomyPurchaseRecoveryTest {
    @Inject
    lateinit var healOwnedMonster: HealOwnedMonsterUseCase

    @Inject
    lateinit var purchaseLevelUpgrade: PurchaseLevelUpgradeUseCase

    @Inject
    lateinit var recoverPurchases: RecoverPurchasesUseCase

    @Inject
    lateinit var economyRepository: EconomyRepository

    @Inject
    lateinit var entityManager: EntityManager

    @BeforeEach
    fun resetGateway() {
        RecoveryCollectionGatewayStub.reset()
    }

    @Test
    fun `uncertain heal outcome is recovered without a second debit`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val idempotencyKey = UUID.randomUUID().toString()
        grantCoins(playerId, 500)
        RecoveryCollectionGatewayStub.failHealApplyOnce = true

        assertThrows(HealPurchaseRetryableException::class.java) {
            healOwnedMonster.execute(playerId, monsterId.toString(), "BASE", idempotencyKey)
        }
        assertEquals("DEBITED", purchaseStatus("purchase_operations", playerId))
        assertEquals(400, economyRepository.walletBalance(playerId))

        makeRecoveryDue("purchase_operations", playerId)
        assertTrue(recoverPurchases.recoverNext(RecoverablePurchaseType.HEAL, Duration.ofMinutes(1), 20))

        assertEquals("COMPLETED", purchaseStatus("purchase_operations", playerId))
        assertEquals(400, economyRepository.walletBalance(playerId))
        assertEquals(2, RecoveryCollectionGatewayStub.healApplyCalls.get())
        assertEquals(1, scalar("SELECT COUNT(*) FROM economy_progression.wallet_transactions WHERE player_id = '$playerId' AND transaction_type = 'POTION_PURCHASE'"))
        assertNull(entityManager.createNativeQuery("SELECT next_attempt_at FROM economy_progression.purchase_operations WHERE player_id = '$playerId'").singleResult)
    }

    @Test
    fun `uncertain upgrade outcome is recovered with one debit and one price increment`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val idempotencyKey = UUID.randomUUID().toString()
        grantCoins(playerId, 1_000)
        RecoveryCollectionGatewayStub.failUpgradeApplyOnce = true

        assertThrows(UpgradePurchaseRetryableException::class.java) {
            purchaseLevelUpgrade.execute(playerId, monsterId.toString(), 0, idempotencyKey)
        }
        assertEquals("DEBITED", purchaseStatus("upgrade_purchase_operations", playerId))
        assertEquals(500, economyRepository.walletBalance(playerId))

        makeRecoveryDue("upgrade_purchase_operations", playerId)
        assertTrue(recoverPurchases.recoverNext(RecoverablePurchaseType.UPGRADE, Duration.ofMinutes(1), 20))

        assertEquals("COMPLETED", purchaseStatus("upgrade_purchase_operations", playerId))
        assertEquals(500, economyRepository.walletBalance(playerId))
        assertEquals(2, RecoveryCollectionGatewayStub.upgradeApplyCalls.get())
        assertEquals(1, scalar("SELECT successful_upgrades FROM economy_progression.monster_upgrade_pricing WHERE player_id = '$playerId' AND owned_monster_id = '$monsterId'"))
        assertEquals(1, scalar("SELECT COUNT(*) FROM economy_progression.wallet_transactions WHERE player_id = '$playerId' AND transaction_type = 'LEVEL_UPGRADE_PURCHASE'"))
        assertNull(entityManager.createNativeQuery("SELECT next_attempt_at FROM economy_progression.upgrade_purchase_operations WHERE player_id = '$playerId'").singleResult)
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

    @Transactional
    fun makeRecoveryDue(table: String, playerId: UUID) {
        entityManager.createNativeQuery(
            "UPDATE economy_progression.$table SET next_attempt_at = NOW() - INTERVAL '1 second' WHERE player_id = :playerId",
        ).setParameter("playerId", playerId).executeUpdate()
    }

    private fun purchaseStatus(table: String, playerId: UUID): String =
        entityManager.createNativeQuery("SELECT status FROM economy_progression.$table WHERE player_id = '$playerId'").singleResult as String

    private fun scalar(sql: String): Long = (entityManager.createNativeQuery(sql).singleResult as Number).toLong()
}
