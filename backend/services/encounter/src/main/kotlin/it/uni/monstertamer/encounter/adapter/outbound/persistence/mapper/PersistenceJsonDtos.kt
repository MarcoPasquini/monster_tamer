package it.uni.monstertamer.encounter.adapter.outbound.persistence.mapper

import com.fasterxml.jackson.annotation.JsonIgnoreProperties

@JsonIgnoreProperties(ignoreUnknown = true)
data class AbilityJsonDto(
    val id: String = "",
    val code: String = "",
    val name: String = "",
    val type: String = "",
    val power: Int = 0,
    val accuracy: Int = 0,
    val description: String = "",
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class TeamMemberSnapshotJsonDto(
    val slotPosition: Int = 1,
    val ownedMonsterId: String = "",
    val speciesId: String = "",
    val speciesCode: String = "",
    val speciesName: String = "",
    val elementType: String = "",
    val imageUrl: String = "",
    val level: Int = 1,
    val initialHp: Int = 1,
    val maxHp: Int = 1,
    val attack: Int = 1,
    val speed: Int = 1,
    val abilities: List<AbilityJsonDto> = emptyList(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class OpponentSnapshotJsonDto(
    val speciesId: String = "",
    val speciesCode: String = "",
    val speciesName: String = "",
    val elementType: String = "",
    val description: String = "",
    val imageUrl: String = "",
    val level: Int = 1,
    val threshold: Int = 0,
    val maxHp: Int = 1,
    val attack: Int = 1,
    val speed: Int = 1,
    val abilities: List<AbilityJsonDto> = emptyList(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class BattleMonsterStateJsonDto(
    val slotPosition: Int = 1,
    val ownedMonsterId: String = "",
    val currentHp: Int = 0,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class TypeEffectivenessPairJsonDto(
    val attackingType: String = "",
    val defendingType: String = "",
    val basisPoints: Int = 100,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class BattleStateJsonDto(
    val opponentCurrentHp: Int = 0,
    val teamStates: List<BattleMonsterStateJsonDto> = emptyList(),
    val knockedOutMonsterIds: List<String>? = emptyList(),
    val typeEffectiveness: List<TypeEffectivenessPairJsonDto> = emptyList(),
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class TurnStepEventJsonDto(
    val stepType: String = "",
    val previousMonsterId: String? = null,
    val newActiveMonsterId: String? = null,
    val forced: Boolean? = null,
    val actor: String? = null,
    val attackerMonsterId: String? = null,
    val attackerSpeciesId: String? = null,
    val abilityId: String? = null,
    val abilityName: String? = null,
    val abilityType: String? = null,
    val hit: Boolean? = null,
    val damageDealt: Int? = null,
    val effectivenessMultiplier: Double? = null,
    val stabApplied: Boolean? = null,
    val defenderRemainingHp: Int? = null,
    val defenderKnockedOut: Boolean? = null,
    val penaltyTriggered: Boolean? = null,
    val flightPenaltyMonsterId: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class TurnSummaryJsonDto(
    val sequenceNumber: Int = 1,
    val turnNumber: Int = 1,
    val actionType: String = "",
    val events: List<TurnStepEventJsonDto> = emptyList(),
    val resultingStatus: String = "",
    val resultingPhase: String = "",
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class PlayerActionJsonDto(
    val type: String = "",
    val abilityId: String? = null,
    val targetOwnedMonsterId: String? = null,
)

@JsonIgnoreProperties(ignoreUnknown = true)
data class ActionResultSnapshotJsonDto(
    val status: String = "",
    val phase: String = "",
    val version: Long = 1L,
    val turnNumber: Int = 1,
    val activeMonsterId: String = "",
    val flightPenaltyMonsterId: String? = null,
    val teamStates: List<BattleMonsterStateJsonDto> = emptyList(),
    val opponentCurrentHp: Int = 0,
    val updatedAt: String = "",
    val completedAt: String? = null,
)
