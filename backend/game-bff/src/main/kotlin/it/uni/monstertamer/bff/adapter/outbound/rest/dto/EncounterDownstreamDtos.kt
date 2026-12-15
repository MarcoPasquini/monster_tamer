package it.uni.monstertamer.bff.adapter.outbound.rest.dto

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import java.time.Instant

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamAbilitySnapshotDto(
    val id: String,
    val code: String,
    val name: String,
    val type: String,
    val power: Int,
    val accuracy: Int,
    val description: String,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamBattleMonsterDto(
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
    val abilities: List<DownstreamAbilitySnapshotDto> = emptyList(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamOpponentBattleDto(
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
    val abilities: List<DownstreamAbilitySnapshotDto> = emptyList(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamImmediateOutcomeDto(
    val outcome: String,
    val completedAt: Instant,
    val totalTurns: Int,
    val threshold: Int,
    val flightPenaltyMonsterId: String? = null,
    val settlementQueued: Boolean,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamEncounterDto(
    val encounterId: String,
    val playerId: String,
    val optionGenerationId: String,
    val status: String,
    val phase: String,
    val version: Long,
    val turnNumber: Int,
    val threshold: Int,
    val activeMonsterId: String,
    val flightPenaltyMonsterId: String? = null,
    val teamMonsters: List<DownstreamBattleMonsterDto> = emptyList(),
    val opponent: DownstreamOpponentBattleDto,
    val immediateResult: DownstreamImmediateOutcomeDto? = null,
    val startedAt: Instant,
    val updatedAt: Instant,
    val completedAt: Instant? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamActiveEncounterDto(
    val active: Boolean,
    val encounter: DownstreamEncounterDto? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamOpponentOptionDto(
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
    val abilities: List<DownstreamAbilitySnapshotDto> = emptyList(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class DownstreamEncounterOptionsDto(
    val optionGenerationId: String,
    val playerId: String,
    val teamVersion: Long,
    val teamHarmonicLevel: Int,
    val options: List<DownstreamOpponentOptionDto> = emptyList(),
    val createdAt: Instant,
    val updatedAt: Instant,
)
