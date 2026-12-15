package it.uni.monstertamer.encounter.adapter.inbound.rest.dto

import com.fasterxml.jackson.annotation.JsonInclude
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import jakarta.validation.constraints.Size
import org.eclipse.microprofile.openapi.annotations.media.Schema
import java.time.Instant

// Request DTOs

class StartEncounterRequest {
    @NotBlank
    @Size(max = 64)
    @field:Schema(required = true, nullable = false)
    var optionGenerationId: String? = null

    @Size(max = 64)
    var selectedSpeciesId: String? = null
}

class ExecuteActionRequest {
    @NotBlank
    @Size(max = 64)
    @field:Schema(required = true, nullable = false)
    var commandId: String? = null

    @NotNull
    @Min(1)
    @field:Schema(required = true, nullable = false)
    var expectedVersion: Long? = null

    @NotBlank
    @Size(max = 32)
    @field:Schema(
        description = "Turn action type",
        required = true,
        nullable = false,
        enumeration = ["ATTACK", "SWITCH", "FLIGHT"],
    )
    var type: String? = null

    @Size(max = 64)
    var abilityId: String? = null

    @Size(max = 64)
    var targetOwnedMonsterId: String? = null
}

// Response DTOs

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

data class OpponentOptionResponse(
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

data class EncounterOptionsResponse(
    val optionGenerationId: String,
    val playerId: String,
    val teamVersion: Long,
    val teamHarmonicLevel: Int,
    @field:Schema(description = "Locked opponent preview (exactly 1 wild opponent)", minItems = 1, maxItems = 1)
    val options: List<OpponentOptionResponse>,
    val createdAt: Instant,
    val updatedAt: Instant,
)

data class BattleMonsterResponse(
    val slotPosition: Int,
    val ownedMonsterId: String,
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    @field:Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"])
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val currentHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    val alive: Boolean,
    val active: Boolean,
    val abilities: List<AbilitySnapshotResponse>,
)

data class OpponentBattleResponse(
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    @field:Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"])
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
    val abilities: List<AbilitySnapshotResponse>,
)

@JsonInclude(JsonInclude.Include.NON_NULL)
data class TurnStepEventResponse(
    @field:Schema(enumeration = ["MONSTER_SWITCHED", "ATTACK_EXECUTED", "FLIGHT_RESOLVED"])
    val stepType: String,
    val previousMonsterId: String? = null,
    val newActiveMonsterId: String? = null,
    val forced: Boolean? = null,
    @field:Schema(enumeration = ["PLAYER", "OPPONENT"])
    val actor: String? = null,
    val attackerMonsterId: String? = null,
    val attackerSpeciesId: String? = null,
    val abilityId: String? = null,
    val abilityName: String? = null,
    @field:Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"])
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

data class TurnSummaryResponse(
    val sequenceNumber: Int,
    val turnNumber: Int,
    @field:Schema(enumeration = ["ATTACK", "SWITCH", "FLIGHT"])
    val actionType: String,
    val events: List<TurnStepEventResponse>,
    @field:Schema(enumeration = ["ACTIVE", "VICTORY", "DEFEAT", "FLIGHT"])
    val resultingStatus: String,
    @field:Schema(enumeration = ["AWAITING_ACTION", "AWAITING_FORCED_SWITCH", "COMPLETED"])
    val resultingPhase: String,
)

@JsonInclude(JsonInclude.Include.NON_NULL)
data class ImmediateOutcomeResponse(
    @field:Schema(enumeration = ["VICTORY", "DEFEAT", "FLIGHT"])
    val outcome: String,
    val completedAt: Instant,
    val totalTurns: Int,
    val threshold: Int,
    val flightPenaltyMonsterId: String?,
    val settlementQueued: Boolean,
)

@JsonInclude(JsonInclude.Include.NON_NULL)
data class EncounterResponse(
    val encounterId: String,
    val playerId: String,
    val optionGenerationId: String,
    @field:Schema(enumeration = ["ACTIVE", "VICTORY", "DEFEAT", "FLIGHT"])
    val status: String,
    @field:Schema(enumeration = ["AWAITING_ACTION", "AWAITING_FORCED_SWITCH", "COMPLETED"])
    val phase: String,
    val version: Long,
    val turnNumber: Int,
    val threshold: Int,
    val activeMonsterId: String,
    val flightPenaltyMonsterId: String?,
    @field:Schema(description = "Ordered active team monsters snapshot (1..3)", minItems = 1, maxItems = 3)
    val teamMonsters: List<BattleMonsterResponse>,
    val opponent: OpponentBattleResponse,
    val lastTurnSummary: TurnSummaryResponse?,
    val immediateResult: ImmediateOutcomeResponse?,
    val startedAt: Instant,
    val updatedAt: Instant,
    val completedAt: Instant?,
)

@JsonInclude(JsonInclude.Include.NON_NULL)
data class ActiveEncounterResponse(
    val active: Boolean,
    val encounter: EncounterResponse?,
)

data class EncounterActionResponse(
    val commandId: String,
    val sequenceNumber: Int,
    val actionAppliedAt: Instant,
    val turnSummary: TurnSummaryResponse,
    val encounter: EncounterResponse,
)

@JsonInclude(JsonInclude.Include.NON_NULL)
data class RecordedActionItemResponse(
    val sequenceNumber: Int,
    val commandId: String,
    @field:Schema(enumeration = ["ATTACK", "SWITCH", "FLIGHT"])
    val actionType: String,
    val abilityId: String?,
    val targetOwnedMonsterId: String?,
    val turnSummary: TurnSummaryResponse,
    val createdAt: Instant,
)

data class EncounterActionLogResponse(
    val encounterId: String,
    val actions: List<RecordedActionItemResponse>,
)
