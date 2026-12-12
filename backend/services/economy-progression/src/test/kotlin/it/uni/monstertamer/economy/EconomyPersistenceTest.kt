package it.uni.monstertamer.economy

import io.quarkus.test.junit.QuarkusTest
import io.quarkus.test.junit.TestProfile
import it.uni.monstertamer.economy.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.economy.application.exception.UpgradePurchaseInProgressException
import it.uni.monstertamer.economy.application.exception.UpgradeQuoteConflictException
import it.uni.monstertamer.economy.application.port.outbound.CollectionHealResult
import it.uni.monstertamer.economy.application.port.outbound.CollectionUpgradeResult
import it.uni.monstertamer.economy.application.port.outbound.EconomyRepository
import it.uni.monstertamer.economy.application.port.outbound.PurchaseOperationStatus
import it.uni.monstertamer.economy.application.usecase.HealPurchaseTransactions
import it.uni.monstertamer.economy.application.usecase.UpgradePurchaseTransactions
import it.uni.monstertamer.economy.domain.model.DailyBonusClaim
import it.uni.monstertamer.economy.domain.model.LevelUpgradePricingRule
import it.uni.monstertamer.economy.domain.model.PotionRule
import it.uni.monstertamer.economy.domain.model.PotionTier
import jakarta.inject.Inject
import jakarta.transaction.Transactional
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@QuarkusTest
@TestProfile(EconomyTestProfile::class)
class EconomyPersistenceTest {
    @Inject
    lateinit var economyRepository: EconomyRepository

    @Inject
    lateinit var healTransactions: HealPurchaseTransactions

    @Inject
    lateinit var upgradeTransactions: UpgradePurchaseTransactions

    @Test
    fun `heal purchase lifecycle persists debit, completion, compensation, and idempotency conflicts`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val now = Instant.parse("2026-12-11T10:00:00Z")
        grantCoins(playerId, 300, LocalDate.of(2026, 12, 11), now)

        val rule = PotionRule(PotionTier.BASE, 100, 25, "v1")
        val op = healTransactions.begin(UUID.randomUUID(), playerId, monsterId, rule, "heal-1", "fp-1", now)
        assertEquals(PurchaseOperationStatus.PENDING, op.status)
        assertTrue(healTransactions.hasSufficientFunds(op.id))

        assertThrows(IdempotencyKeyReusedException::class.java) {
            healTransactions.begin(UUID.randomUUID(), playerId, monsterId, rule, "heal-1", "fp-other", now)
        }

        val debited = healTransactions.debit(op.id, now)
        assertEquals(PurchaseOperationStatus.DEBITED, debited.status)
        assertEquals(200, debited.responseBalanceCoins)

        val completed = healTransactions.complete(
            op.id,
            CollectionHealResult(UUID.randomUUID(), 25, 75, 100),
            now,
        )
        assertEquals(PurchaseOperationStatus.COMPLETED, completed.status)
        assertEquals(25, completed.healedAmountHp)
        assertEquals(200, economyRepository.walletBalance(playerId))

        val op2 = healTransactions.begin(UUID.randomUUID(), playerId, monsterId, rule, "heal-2", "fp-2", now)
        healTransactions.debit(op2.id, now)
        assertEquals(100, economyRepository.walletBalance(playerId))

        healTransactions.requireCompensation(op2.id, "MONSTER_ALREADY_FULL_HP", now)
        val compensated = healTransactions.compensate(op2.id, now)
        assertEquals(PurchaseOperationStatus.COMPENSATED, compensated.status)
        assertEquals(200, compensated.responseBalanceCoins)
        assertEquals(200, economyRepository.walletBalance(playerId))
    }

    @Test
    fun `upgrade purchase lifecycle enforces active-purchase lock, quote version, debit, and pricing progression`() {
        val playerId = UUID.randomUUID()
        val monsterId = UUID.randomUUID()
        val now = Instant.parse("2026-12-11T11:00:00Z")
        grantCoins(playerId, 1_500, LocalDate.of(2026, 12, 11), now)

        val rule = LevelUpgradePricingRule(500, 150, "v1")
        val op = upgradeTransactions.begin(UUID.randomUUID(), playerId, monsterId, 0, rule, "upg-1", "fp-u1", now)
        assertEquals(500, op.priceCoins)
        assertTrue(upgradeTransactions.pricingState(playerId, monsterId).purchaseInProgress)

        assertThrows(UpgradePurchaseInProgressException::class.java) {
            upgradeTransactions.begin(UUID.randomUUID(), playerId, monsterId, 0, rule, "upg-2", "fp-u2", now)
        }

        val debited = upgradeTransactions.debit(op.id, expectedLevel = 3, now = now)
        assertEquals(PurchaseOperationStatus.DEBITED, debited.status)
        assertEquals(3, debited.expectedLevel)
        assertEquals(1_000, debited.responseBalanceCoins)

        val completed = upgradeTransactions.complete(
            op.id,
            CollectionUpgradeResult(UUID.randomUUID(), 4),
            now,
        )
        assertEquals(PurchaseOperationStatus.COMPLETED, completed.status)
        assertEquals(4, completed.newLevel)

        val nextState = upgradeTransactions.pricingState(playerId, monsterId)
        assertEquals(1, nextState.successfulUpgrades)
        assertFalse(nextState.purchaseInProgress)

        assertThrows(UpgradeQuoteConflictException::class.java) {
            upgradeTransactions.begin(UUID.randomUUID(), playerId, monsterId, 0, rule, "upg-stale", "fp-stale", now)
        }
    }

    @Transactional
    fun grantCoins(playerId: UUID, amount: Long, gameDate: LocalDate, now: Instant) {
        economyRepository.createAndLockWallet(playerId, now)
        economyRepository.recordDailyBonusClaim(
            playerId = playerId,
            claim = DailyBonusClaim(UUID.randomUUID(), gameDate, 1, amount),
            idempotencyKey = "seed-${UUID.randomUUID()}",
            requestFingerprint = "seed",
            now = now,
        )
    }
}
