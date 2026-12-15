package it.uni.monstertamer.bff.application.result

import it.uni.monstertamer.bff.domain.policy.SectionStatus
import it.uni.monstertamer.bff.domain.policy.UpstreamService
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

data class AvatarViewResult(
    val id: UUID,
    val code: String,
    val name: String,
    val imageKey: String,
    val imageUrl: String,
)

data class PlayerProfileSnapshot(
    val playerId: UUID,
    val username: String?,
    val displayName: String?,
    val avatar: AvatarViewResult?,
    val timezone: String,
    val initialized: Boolean,
    val initializationStatus: String,
    val initializedAt: Instant?,
    val version: Long,
    val createdAt: Instant?,
    val updatedAt: Instant?,
)

data class PublicPlayerSummarySnapshot(
    val playerId: UUID,
    val username: String?,
    val displayName: String?,
    val avatar: AvatarViewResult?,
)

data class FriendRequestPreviewResult(
    val friendshipId: UUID,
    val requesterId: UUID,
    val addresseeId: UUID,
    val otherPlayer: PublicPlayerSummarySnapshot,
    val createdAt: Instant,
)

data class FriendsOverviewSnapshot(
    val friendsCount: Int,
    val pendingReceivedCount: Int,
    val pendingSentCount: Int,
    val pendingReceivedPreview: List<FriendRequestPreviewResult>,
)

data class MonsterAbilityResult(
    val id: UUID,
    val code: String,
    val name: String,
    val type: String,
    val power: Int,
    val accuracy: Int,
    val description: String,
)

data class SpeciesStatsResult(
    val hp: Int,
    val attack: Int,
    val speed: Int,
)

data class StarterSpeciesSnapshot(
    val id: UUID,
    val code: String,
    val name: String,
    val type: String,
    val description: String,
    val imageUrl: String,
    val asciiArtUrl: String,
    val baseStats: SpeciesStatsResult,
    val abilities: List<MonsterAbilityResult>,
)

data class OwnedMonsterSnapshot(
    val id: UUID,
    val playerId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val currentHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val status: String,
    val inTeam: Boolean,
    val teamSlotPosition: Int?,
    val abilities: List<MonsterAbilityResult>,
    val acquiredAt: Instant,
    val updatedAt: Instant,
)

data class RosterSnapshot(
    val monsters: List<OwnedMonsterSnapshot>,
    val totalCount: Int,
    val availableCount: Int,
    val knockedDownCount: Int,
)

data class TeamSlotSnapshot(
    val slotPosition: Int,
    val monster: OwnedMonsterSnapshot,
)

data class TeamSnapshot(
    val teamId: UUID?,
    val playerId: UUID,
    val version: Long,
    val valid: Boolean,
    val validationErrors: List<String>,
    val slots: List<TeamSlotSnapshot>,
    val updatedAt: Instant?,
)

data class WalletSnapshot(
    val balanceCoins: Long,
)

data class DailyBonusSnapshot(
    val gameDate: LocalDate,
    val walletBalanceCoins: Long,
    val claimedToday: Boolean,
    val streakDaysIfClaimedToday: Int,
    val todayRewardCoins: Long,
    val nextGameDate: LocalDate,
    val nextDayRewardCoins: Long,
    val claimedDatesThisMonth: List<LocalDate>,
)

data class PotionOptionSnapshot(
    val tier: String,
    val priceCoins: Long,
    val healAmountHp: Int,
)

data class LevelUpgradeQuoteSnapshot(
    val ownedMonsterId: UUID,
    val currentLevel: Int,
    val priceCoins: Long,
    val successfulUpgradeCount: Int,
    val pricingRuleVersion: String,
)

data class UpgradeQuoteViewResult(
    val eligible: Boolean,
    val priceCoins: Long?,
    val successfulUpgradeCount: Int?,
    val pricingRuleVersion: String?,
    val affordable: Boolean?,
    val ineligibilityReason: String?,
)

data class EnrichedOwnedMonsterResult(
    val id: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val currentHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val status: String,
    val inTeam: Boolean,
    val teamSlotPosition: Int?,
    val abilities: List<MonsterAbilityResult>,
    val acquiredAt: Instant,
    val updatedAt: Instant,
    val nextUpgradeQuote: UpgradeQuoteViewResult?,
)

data class BattleMonsterSnapshot(
    val slotPosition: Int,
    val ownedMonsterId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val currentHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val alive: Boolean,
    val active: Boolean,
    val abilities: List<MonsterAbilityResult>,
)

data class OpponentBattleSnapshot(
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val description: String,
    val imageUrl: String,
    val level: Int,
    val threshold: Int,
    val currentHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val alive: Boolean,
    val abilities: List<MonsterAbilityResult>,
)

data class ImmediateOutcomeSnapshot(
    val outcome: String,
    val completedAt: Instant,
    val totalTurns: Int,
    val threshold: Int,
    val flightPenaltyMonsterId: UUID?,
    val settlementQueued: Boolean,
)

data class EncounterSnapshot(
    val encounterId: UUID,
    val playerId: UUID,
    val optionGenerationId: UUID,
    val status: String,
    val phase: String,
    val version: Long,
    val turnNumber: Int,
    val threshold: Int,
    val activeMonsterId: UUID,
    val flightPenaltyMonsterId: UUID?,
    val teamMonsters: List<BattleMonsterSnapshot>,
    val opponent: OpponentBattleSnapshot,
    val immediateResult: ImmediateOutcomeSnapshot?,
    val startedAt: Instant,
    val updatedAt: Instant,
    val completedAt: Instant?,
)

data class ActiveEncounterSnapshot(
    val active: Boolean,
    val encounter: EncounterSnapshot?,
)

data class OpponentOptionSnapshot(
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val description: String,
    val imageUrl: String,
    val level: Int,
    val threshold: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val abilities: List<MonsterAbilityResult>,
)

data class EncounterOptionsSnapshot(
    val optionGenerationId: UUID,
    val playerId: UUID,
    val teamVersion: Long,
    val teamHarmonicLevel: Int,
    val options: List<OpponentOptionSnapshot>,
    val createdAt: Instant,
    val updatedAt: Instant,
)

data class SettlementRewardSnapshot(
    val baseCoins: Long,
    val duplicateBonusCoins: Long,
    val totalCoins: Long,
    val walletTransactionId: UUID?,
)

data class SettlementMonsterSnapshot(
    val ownedMonsterId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val previousLevel: Int?,
    val currentHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val status: String,
)

data class SettlementLostMonsterSnapshot(
    val ownedMonsterId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
)

data class SettlementConsequencesSnapshot(
    val acquisitionOutcome: String,
    val acquiredMonster: SettlementMonsterSnapshot?,
    val upgradedMonster: SettlementMonsterSnapshot?,
    val duplicateSpeciesId: UUID?,
    val lostMonsterIds: List<UUID>,
    val lostMonsters: List<SettlementLostMonsterSnapshot>,
    val knockedDownMonsters: List<SettlementMonsterSnapshot>,
)

data class SettlementStatusSnapshot(
    val encounterId: UUID,
    val settlementId: UUID,
    val status: String,
    val outcome: String,
    val completedAt: Instant,
    val settledAt: Instant?,
    val rewards: SettlementRewardSnapshot?,
    val consequences: SettlementConsequencesSnapshot?,
)

data class HistoryOpponentSummarySnapshot(
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val threshold: Int,
)

data class HistoryTeamMemberSummarySnapshot(
    val slotPosition: Int,
    val ownedMonsterId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val initialHp: Int,
    val remainingHp: Int,
    val maxHp: Int,
)

data class HistoryRewardSummarySnapshot(
    val totalCoins: Long,
    val baseCoins: Long,
    val duplicateBonusCoins: Long,
    val walletTransactionId: UUID?,
)

data class HistoryMonsterHeadlineSnapshot(
    val ownedMonsterId: UUID,
    val speciesId: UUID,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val previousLevel: Int?,
)

data class HistoryConsequenceSummarySnapshot(
    val acquisitionOutcome: String,
    val acquiredMonster: HistoryMonsterHeadlineSnapshot?,
    val upgradedMonster: HistoryMonsterHeadlineSnapshot?,
    val duplicateSpeciesId: UUID?,
    val lostMonsters: List<HistoryMonsterHeadlineSnapshot>,
    val knockedDownMonsters: List<HistoryMonsterHeadlineSnapshot>,
)

data class EncounterHistorySummarySnapshot(
    val historyId: UUID,
    val encounterId: UUID,
    val settlementId: UUID,
    val playerId: UUID,
    val outcome: String,
    val completedAt: Instant,
    val settledAt: Instant,
    val recordedAt: Instant,
    val totalTurns: Int,
    val threshold: Int,
    val opponent: HistoryOpponentSummarySnapshot,
    val team: List<HistoryTeamMemberSummarySnapshot>,
    val rewards: HistoryRewardSummarySnapshot,
    val consequences: HistoryConsequenceSummarySnapshot,
)

data class EncounterHistoryListSnapshot(
    val entries: List<EncounterHistorySummarySnapshot>,
    val totalCount: Long,
    val limit: Int,
    val offset: Int,
    val hasMore: Boolean,
)

data class DegradedServiceNotice(
    val service: UpstreamService,
    val section: String,
    val status: SectionStatus,
    val code: String,
    val message: String,
)

data class ScreenWarning(
    val code: String,
    val section: String,
    val message: String,
)
