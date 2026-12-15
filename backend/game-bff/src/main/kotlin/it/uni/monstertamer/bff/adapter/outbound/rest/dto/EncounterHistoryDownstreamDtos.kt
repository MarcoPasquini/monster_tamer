package it.uni.monstertamer.bff.adapter.outbound.rest.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import java.time.Instant

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamHistoryOpponentSummaryDto(
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val threshold: Int,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamHistoryTeamMemberSummaryDto(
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

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamHistoryRewardSummaryDto(
    val totalCoins: Long,
    val baseCoins: Long,
    val duplicateBonusCoins: Long,
    val walletTransactionId: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamHistoryMonsterHeadlineDto(
    val ownedMonsterId: String,
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val previousLevel: Int? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamHistoryConsequenceSummaryDto(
    val acquisitionOutcome: String,
    val acquiredMonster: DownstreamHistoryMonsterHeadlineDto? = null,
    val upgradedMonster: DownstreamHistoryMonsterHeadlineDto? = null,
    val duplicateSpeciesId: String? = null,
    val lostMonsters: List<DownstreamHistoryMonsterHeadlineDto> = emptyList(),
    val knockedDownMonsters: List<DownstreamHistoryMonsterHeadlineDto> = emptyList(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamEncounterHistorySummaryDto(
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
    val opponent: DownstreamHistoryOpponentSummaryDto,
    val team: List<DownstreamHistoryTeamMemberSummaryDto> = emptyList(),
    val rewards: DownstreamHistoryRewardSummaryDto,
    val consequences: DownstreamHistoryConsequenceSummaryDto,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamEncounterHistoryListDto(
    val entries: List<DownstreamEncounterHistorySummaryDto> = emptyList(),
    val totalCount: Long,
    val limit: Int,
    val offset: Int,
    val hasMore: Boolean,
)
