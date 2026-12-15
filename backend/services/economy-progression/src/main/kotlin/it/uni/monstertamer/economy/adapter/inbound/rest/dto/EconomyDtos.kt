package it.uni.monstertamer.economy.adapter.inbound.rest.dto

import java.time.Instant
import java.time.LocalDate
import java.util.UUID

data class WalletResponse(
    val balanceCoins: Long,
)

data class InitializeWalletRequest(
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
    val ownedMonsterId: String? = null,
    val potionTier: String? = null,
)

data class PotionOptionResponse(
    val tier: String,
    val priceCoins: Long,
    val healAmountHp: Int,
)

data class HealPurchaseResponse(
    val operationId: UUID,
    val ownedMonsterId: UUID,
    val potionTier: String,
    val coinsSpent: Long,
    val healedAmountHp: Int,
    val currentHp: Int,
    val maxHp: Int,
    val walletBalanceCoins: Long,
)

data class LevelUpgradePurchaseRequest(
    val ownedMonsterId: String? = null,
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
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val previousLevel: Int? = null,
    val currentHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val status: String,
)

data class SettlementLostMonsterResponse(
    val ownedMonsterId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
)

data class EncounterSettlementConsequencesResponse(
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
    val status: String,
    val outcome: String,
    val completedAt: Instant,
    val settledAt: Instant?,
    val rewards: EncounterSettlementRewardResponse?,
    val consequences: EncounterSettlementConsequencesResponse?,
)
