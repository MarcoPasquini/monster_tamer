package it.uni.monstertamer.history.adapter.inbound.rest.dto

import org.eclipse.microprofile.openapi.annotations.media.Schema
import java.time.Instant

data class AbilitySnapshotResponse(
    val id: String,
    val code: String,
    val name: String,
    @field:Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"])
    val type: String,
    val power: Int,
    val accuracy: Int,
    val description: String,
)

data class OpponentSummaryResponse(
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    @field:Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"])
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val threshold: Int,
)

data class OpponentDetailResponse(
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    @field:Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"])
    val elementType: String,
    val description: String,
    val imageUrl: String,
    val level: Int,
    val threshold: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val abilities: List<AbilitySnapshotResponse>,
)

data class TeamMemberSummaryResponse(
    val slotPosition: Int,
    val ownedMonsterId: String,
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    @field:Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"])
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val initialHp: Int,
    val remainingHp: Int,
    val maxHp: Int,
)

data class TeamMemberDetailResponse(
    val slotPosition: Int,
    val ownedMonsterId: String,
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    @field:Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"])
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val initialHp: Int,
    val remainingHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val abilities: List<AbilitySnapshotResponse>,
)

data class RewardSummaryResponse(
    val totalCoins: Long,
    val baseCoins: Long,
    val duplicateBonusCoins: Long,
    val walletTransactionId: String?,
)

data class MonsterHeadlineResponse(
    val ownedMonsterId: String,
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    @field:Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"])
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val previousLevel: Int? = null,
)

data class SettledMonsterResponse(
    val ownedMonsterId: String,
    val speciesId: String,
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

data class LostMonsterResponse(
    val ownedMonsterId: String,
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    @field:Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"])
    val elementType: String,
    val imageUrl: String,
    val level: Int,
)

data class ConsequenceListSummaryResponse(
    @field:Schema(enumeration = ["NONE", "ACQUIRED", "UPGRADED", "DUPLICATE_BONUS_ELIGIBLE"])
    val acquisitionOutcome: String,
    val acquiredMonster: MonsterHeadlineResponse?,
    val upgradedMonster: MonsterHeadlineResponse?,
    val duplicateSpeciesId: String?,
    val lostMonsters: List<MonsterHeadlineResponse>,
    val knockedDownMonsters: List<MonsterHeadlineResponse>,
)

data class ConsequenceDetailResponse(
    @field:Schema(enumeration = ["NONE", "ACQUIRED", "UPGRADED", "DUPLICATE_BONUS_ELIGIBLE"])
    val acquisitionOutcome: String,
    val acquiredMonster: SettledMonsterResponse?,
    val upgradedMonster: SettledMonsterResponse?,
    val duplicateSpeciesId: String?,
    val lostMonsters: List<LostMonsterResponse>,
    val knockedDownMonsters: List<SettledMonsterResponse>,
)

data class EncounterHistorySummaryResponse(
    val historyId: String,
    val encounterId: String,
    val settlementId: String,
    val playerId: String,
    @field:Schema(enumeration = ["VICTORY", "DEFEAT", "FLIGHT"])
    val outcome: String,
    val completedAt: Instant,
    val settledAt: Instant,
    val recordedAt: Instant,
    val totalTurns: Int,
    val threshold: Int,
    val opponent: OpponentSummaryResponse,
    @field:Schema(minItems = 1, maxItems = 3)
    val team: List<TeamMemberSummaryResponse>,
    val rewards: RewardSummaryResponse,
    val consequences: ConsequenceListSummaryResponse,
)

data class EncounterHistoryListResponse(
    val entries: List<EncounterHistorySummaryResponse>,
    val totalCount: Long,
    val limit: Int,
    val offset: Int,
    val hasMore: Boolean,
)

data class EncounterHistoryDetailResponse(
    val historyId: String,
    val encounterId: String,
    val settlementId: String,
    val playerId: String,
    @field:Schema(enumeration = ["VICTORY", "DEFEAT", "FLIGHT"])
    val outcome: String,
    val completedAt: Instant,
    val settledAt: Instant,
    val recordedAt: Instant,
    val totalTurns: Int,
    val threshold: Int,
    val opponent: OpponentDetailResponse,
    @field:Schema(minItems = 1, maxItems = 3)
    val team: List<TeamMemberDetailResponse>,
    val rewards: RewardSummaryResponse,
    val consequences: ConsequenceDetailResponse,
)
