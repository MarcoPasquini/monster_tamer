package it.uni.monstertamer.economy.adapter.inbound.rest.dto

import org.eclipse.microprofile.openapi.annotations.media.Schema
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

data class WalletResponse(
    val balanceCoins: Long,
)

data class InitializeWalletRequest(
    @field:Schema(
        description = "Player UUID whose wallet should be initialized",
        format = "uuid",
        required = true,
        nullable = false,
    )
    val playerId: String? = null,
)

data class InitializeWalletResponse(
    val operationId: UUID,
    val playerId: UUID,
    val balanceCoins: Long,
)

data class DailyBonusStatusResponse(
    val gameDate: LocalDate,
    val walletBalanceCoins: Long,
    val claimedToday: Boolean,
    val streakDaysIfClaimedToday: Int,
    val todayRewardCoins: Long,
    val nextGameDate: LocalDate,
    val nextDayRewardCoins: Long,
    val claimedDatesThisMonth: List<LocalDate>,
)

data class ClaimDailyBonusResponse(
    val gameDate: LocalDate,
    val streakDays: Int,
    val coinsGranted: Long,
    val walletBalanceCoins: Long,
    val nextGameDate: LocalDate,
    val nextDayRewardCoins: Long,
    val alreadyClaimed: Boolean,
)

data class HealPurchaseRequest(
    @field:Schema(description = "UUID of the owned monster to heal", format = "uuid", required = true, nullable = false)
    val ownedMonsterId: String? = null,
    @field:Schema(description = "Potion tier to purchase", required = true, nullable = false, enumeration = ["BASE", "PRO", "ULTRA"])
    val potionTier: String? = null,
)

data class PotionOptionResponse(
    @field:Schema(enumeration = ["BASE", "PRO", "ULTRA"])
    val tier: String,
    val priceCoins: Long,
    val healAmountHp: Int,
)

data class HealPurchaseResponse(
    val operationId: UUID,
    val ownedMonsterId: UUID,
    @field:Schema(enumeration = ["BASE", "PRO", "ULTRA"])
    val potionTier: String,
    val coinsSpent: Long,
    val healedAmountHp: Int,
    val currentHp: Int,
    val maxHp: Int,
    val walletBalanceCoins: Long,
)

data class LevelUpgradePurchaseRequest(
    @field:Schema(description = "UUID of the owned monster to upgrade", format = "uuid", required = true, nullable = false)
    val ownedMonsterId: String? = null,
    @field:Schema(description = "Expected current count of prior paid upgrades quoted to the player", minimum = "0")
    val expectedSuccessfulUpgradeCount: Int? = null,
)

data class LevelUpgradeQuoteResponse(
    val ownedMonsterId: UUID,
    val currentLevel: Int,
    val priceCoins: Long,
    val successfulUpgradeCount: Int,
    val pricingRuleVersion: String,
)

data class LevelUpgradePurchaseResponse(
    val operationId: UUID,
    val ownedMonsterId: UUID,
    val coinsSpent: Long,
    val newLevel: Int,
    val successfulUpgradeCount: Int,
    val walletBalanceCoins: Long,
)

data class EncounterSettlementRewardResponse(
    val baseCoins: Long,
    val duplicateBonusCoins: Long,
    val totalCoins: Long,
    val walletTransactionId: UUID?,
)

data class SettlementMonsterResponse(
    val ownedMonsterId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    @field:Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"])
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val previousLevel: Int? = null,
    val currentHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    @field:Schema(enumeration = ["AVAILABLE", "KNOCKED_DOWN"])
    val status: String,
)

data class SettlementLostMonsterResponse(
    val ownedMonsterId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    @field:Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"])
    val elementType: String,
    val imageUrl: String,
    val level: Int,
)

data class EncounterSettlementConsequencesResponse(
    @field:Schema(enumeration = ["NONE", "ACQUIRED", "UPGRADED", "DUPLICATE_BONUS_ELIGIBLE"])
    val acquisitionOutcome: String,
    val acquiredMonster: SettlementMonsterResponse?,
    val upgradedMonster: SettlementMonsterResponse?,
    val duplicateSpeciesId: UUID?,
    val lostMonsterIds: List<UUID>,
    val lostMonsters: List<SettlementLostMonsterResponse>,
    val knockedDownMonsters: List<SettlementMonsterResponse>,
)

data class EncounterSettlementStatusResponse(
    val encounterId: UUID,
    val settlementId: UUID,
    @field:Schema(enumeration = ["PENDING", "COLLECTION_APPLIED", "COMPLETED", "FAILED"])
    val status: String,
    @field:Schema(enumeration = ["VICTORY", "DEFEAT", "FLIGHT"])
    val outcome: String,
    val completedAt: Instant,
    val settledAt: Instant?,
    val rewards: EncounterSettlementRewardResponse?,
    val consequences: EncounterSettlementConsequencesResponse?,
)
