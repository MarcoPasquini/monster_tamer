package it.uni.monstertamer.bff.adapter.inbound.rest.dto

import it.uni.monstertamer.bff.domain.policy.SectionStatus
import org.eclipse.microprofile.openapi.annotations.media.Schema
import java.time.Instant
import java.time.LocalDate

@Schema(description = "Avatar summary")
data class AvatarDto(
    val id: String,
    val code: String,
    val name: String,
    val imageKey: String,
    val imageUrl: String,
)

@Schema(description = "Player profile view")
data class PlayerProfileDto(
    val playerId: String,
    val username: String?,
    val displayName: String?,
    val avatar: AvatarDto?,
    val timezone: String,
    val initialized: Boolean,
    val initializationStatus: String,
    val initializedAt: Instant?,
    val version: Long,
    val createdAt: Instant?,
    val updatedAt: Instant?,
)

@Schema(description = "Public summary of another player")
data class PublicPlayerSummaryDto(
    val playerId: String,
    val username: String?,
    val displayName: String?,
    val avatar: AvatarDto?,
)

@Schema(description = "Pending received friend request preview")
data class FriendRequestPreviewDto(
    val friendshipId: String,
    val requesterId: String,
    val addresseeId: String,
    val otherPlayer: PublicPlayerSummaryDto,
    val createdAt: Instant,
)

@Schema(description = "Friends count and pending requests preview")
data class FriendsOverviewDto(
    val friendsCount: Int,
    val pendingReceivedCount: Int,
    val pendingSentCount: Int,
    val pendingReceivedPreview: List<FriendRequestPreviewDto>,
)

@Schema(description = "Monster ability view")
data class MonsterAbilityDto(
    val id: String,
    val code: String,
    val name: String,
    val type: String,
    val power: Int,
    val accuracy: Int,
    val description: String,
)

@Schema(description = "Species base stats")
data class SpeciesStatsDto(
    val hp: Int,
    val attack: Int,
    val speed: Int,
)

@Schema(description = "Starter species option from Monster Catalog")
data class StarterSpeciesDto(
    val id: String,
    val code: String,
    val name: String,
    val type: String,
    val description: String,
    val imageUrl: String,
    val asciiArtUrl: String,
    val baseStats: SpeciesStatsDto,
    val abilities: List<MonsterAbilityDto>,
)

@Schema(description = "Daily bonus status and monthly calendar")
data class DailyBonusStatusDto(
    val gameDate: LocalDate,
    val walletBalanceCoins: Long,
    val claimedToday: Boolean,
    val streakDaysIfClaimedToday: Int,
    val todayRewardCoins: Long,
    val nextGameDate: LocalDate,
    val nextDayRewardCoins: Long,
    val claimedDatesThisMonth: List<LocalDate>,
)

@Schema(description = "Configured healing potion tier option")
data class PotionOptionDto(
    val tier: String,
    val priceCoins: Long,
    val healAmountHp: Int,
)

@Schema(description = "Next paid level-up quote for an owned monster")
data class UpgradeQuoteDto(
    val eligible: Boolean,
    val priceCoins: Long?,
    val successfulUpgradeCount: Int?,
    val pricingRuleVersion: String?,
    val affordable: Boolean?,
    val ineligibilityReason: String?,
)

@Schema(description = "Owned monster enriched with next upgrade quote")
data class OwnedMonsterSummaryDto(
    val id: String,
    val speciesId: String,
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
    val abilities: List<MonsterAbilityDto>,
    val acquiredAt: Instant,
    val updatedAt: Instant,
    val nextUpgradeQuote: UpgradeQuoteDto?,
)

@Schema(description = "Active team slot")
data class TeamSlotDto(
    val slotPosition: Int,
    val monster: OwnedMonsterSummaryDto,
)

@Schema(description = "Current active team configuration and validity")
data class TeamDto(
    val teamId: String?,
    val playerId: String,
    val version: Long,
    val valid: Boolean,
    val validationErrors: List<String>,
    val slots: List<TeamSlotDto>,
    val updatedAt: Instant?,
)

@Schema(description = "Active battle monster snapshot")
data class BattleMonsterDto(
    val slotPosition: Int,
    val ownedMonsterId: String,
    val speciesId: String,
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
    val abilities: List<MonsterAbilityDto>,
)

@Schema(description = "Active encounter opponent snapshot")
data class OpponentBattleDto(
    val speciesId: String,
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
    val abilities: List<MonsterAbilityDto>,
)

@Schema(description = "Immediate battle outcome when encounter finished")
data class ImmediateOutcomeDto(
    val outcome: String,
    val completedAt: Instant,
    val totalTurns: Int,
    val threshold: Int,
    val flightPenaltyMonsterId: String?,
    val settlementQueued: Boolean,
)

@Schema(description = "Active or resumable encounter state")
data class EncounterDto(
    val encounterId: String,
    val playerId: String,
    val optionGenerationId: String,
    val status: String,
    val phase: String,
    val version: Long,
    val turnNumber: Int,
    val threshold: Int,
    val activeMonsterId: String,
    val flightPenaltyMonsterId: String?,
    val teamMonsters: List<BattleMonsterDto>,
    val opponent: OpponentBattleDto,
    val immediateResult: ImmediateOutcomeDto?,
    val startedAt: Instant,
    val updatedAt: Instant,
    val completedAt: Instant?,
)

@Schema(description = "Locked opponent preview option")
data class OpponentOptionDto(
    val speciesId: String,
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
    val abilities: List<MonsterAbilityDto>,
)

@Schema(description = "Locked encounter opponent preview bound to current team")
data class EncounterOptionsDto(
    val optionGenerationId: String,
    val playerId: String,
    val teamVersion: Long,
    val teamHarmonicLevel: Int,
    val options: List<OpponentOptionDto>,
    val createdAt: Instant,
    val updatedAt: Instant,
)

@Schema(description = "Settlement coin rewards")
data class SettlementRewardDto(
    val baseCoins: Long,
    val duplicateBonusCoins: Long,
    val totalCoins: Long,
    val walletTransactionId: String?,
)

@Schema(description = "Settlement monster consequence snapshot")
data class SettlementMonsterDto(
    val ownedMonsterId: String,
    val speciesId: String,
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

@Schema(description = "Permanently lost monster summary")
data class SettlementLostMonsterDto(
    val ownedMonsterId: String,
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
)

@Schema(description = "Settlement collection consequences")
data class SettlementConsequencesDto(
    val acquisitionOutcome: String,
    val acquiredMonster: SettlementMonsterDto?,
    val upgradedMonster: SettlementMonsterDto?,
    val duplicateSpeciesId: String?,
    val lostMonsterIds: List<String>,
    val lostMonsters: List<SettlementLostMonsterDto>,
    val knockedDownMonsters: List<SettlementMonsterDto>,
)

@Schema(description = "Authoritative encounter settlement status")
data class SettlementStatusDto(
    val encounterId: String,
    val settlementId: String,
    val status: String,
    val outcome: String,
    val completedAt: Instant,
    val settledAt: Instant?,
    val rewards: SettlementRewardDto?,
    val consequences: SettlementConsequencesDto?,
)

@Schema(description = "Settled encounter history opponent summary")
data class HistoryOpponentSummaryDto(
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val threshold: Int,
)

@Schema(description = "Settled encounter history team member summary")
data class HistoryTeamMemberSummaryDto(
    val slotPosition: Int,
    val ownedMonsterId: String,
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val initialHp: Int,
    val remainingHp: Int,
    val maxHp: Int,
)

@Schema(description = "Settled encounter history reward summary")
data class HistoryRewardSummaryDto(
    val totalCoins: Long,
    val baseCoins: Long,
    val duplicateBonusCoins: Long,
    val walletTransactionId: String?,
)

@Schema(description = "Settled encounter history monster headline")
data class HistoryMonsterHeadlineDto(
    val ownedMonsterId: String,
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val previousLevel: Int?,
)

@Schema(description = "Settled encounter history consequence summary")
data class HistoryConsequenceSummaryDto(
    val acquisitionOutcome: String,
    val acquiredMonster: HistoryMonsterHeadlineDto?,
    val upgradedMonster: HistoryMonsterHeadlineDto?,
    val duplicateSpeciesId: String?,
    val lostMonsters: List<HistoryMonsterHeadlineDto>,
    val knockedDownMonsters: List<HistoryMonsterHeadlineDto>,
)

@Schema(description = "Settled encounter history entry summary")
data class EncounterHistorySummaryDto(
    val historyId: String,
    val encounterId: String,
    val settlementId: String,
    val playerId: String,
    val outcome: String,
    val completedAt: Instant,
    val settledAt: Instant,
    val recordedAt: Instant,
    val totalTurns: Int,
    val threshold: Int,
    val opponent: HistoryOpponentSummaryDto,
    val team: List<HistoryTeamMemberSummaryDto>,
    val rewards: HistoryRewardSummaryDto,
    val consequences: HistoryConsequenceSummaryDto,
)

@Schema(description = "Recent encounter history list")
data class EncounterHistoryListDto(
    val entries: List<EncounterHistorySummaryDto>,
    val totalCount: Long,
    val limit: Int,
    val offset: Int,
    val hasMore: Boolean,
)

@Schema(description = "Non-fatal screen warning")
data class ScreenWarningDto(
    val code: String,
    val section: String,
    val message: String,
)

@Schema(description = "Degraded optional downstream service notice")
data class DegradedServiceDto(
    val service: String,
    val section: String,
    val status: SectionStatus,
    val code: String,
    val message: String,
)
