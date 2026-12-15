package it.uni.monstertamer.bff.adapter.outbound.rest.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import java.time.Instant
import java.time.LocalDate

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamWalletDto(
    val balanceCoins: Long,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamDailyBonusStatusDto(
    val gameDate: LocalDate,
    val walletBalanceCoins: Long,
    val claimedToday: Boolean,
    val streakDaysIfClaimedToday: Int,
    val todayRewardCoins: Long,
    val nextGameDate: LocalDate,
    val nextDayRewardCoins: Long,
    val claimedDatesThisMonth: List<LocalDate> = emptyList(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamPotionOptionDto(
    val tier: String,
    val priceCoins: Long,
    val healAmountHp: Int,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamLevelUpgradeQuoteDto(
    val ownedMonsterId: String,
    val currentLevel: Int,
    val priceCoins: Long,
    val successfulUpgradeCount: Int,
    val pricingRuleVersion: String,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamSettlementRewardDto(
    val baseCoins: Long,
    val duplicateBonusCoins: Long,
    val totalCoins: Long,
    val walletTransactionId: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamSettlementMonsterDto(
    val ownedMonsterId: String,
    val speciesId: String,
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

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamSettlementLostMonsterDto(
    val ownedMonsterId: String,
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamSettlementConsequencesDto(
    val acquisitionOutcome: String,
    val acquiredMonster: DownstreamSettlementMonsterDto? = null,
    val upgradedMonster: DownstreamSettlementMonsterDto? = null,
    val duplicateSpeciesId: String? = null,
    val lostMonsterIds: List<String> = emptyList(),
    val lostMonsters: List<DownstreamSettlementLostMonsterDto> = emptyList(),
    val knockedDownMonsters: List<DownstreamSettlementMonsterDto> = emptyList(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamSettlementStatusDto(
    val encounterId: String,
    val settlementId: String,
    val status: String,
    val outcome: String,
    val completedAt: Instant,
    val settledAt: Instant? = null,
    val rewards: DownstreamSettlementRewardDto? = null,
    val consequences: DownstreamSettlementConsequencesDto? = null,
)
