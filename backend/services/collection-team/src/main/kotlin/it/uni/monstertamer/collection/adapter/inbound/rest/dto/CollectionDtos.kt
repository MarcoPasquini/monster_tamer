package it.uni.monstertamer.collection.adapter.inbound.rest.dto

import jakarta.validation.Valid
import jakarta.validation.constraints.Min
import jakarta.validation.constraints.NotBlank
import jakarta.validation.constraints.NotNull
import org.eclipse.microprofile.openapi.annotations.media.Schema
import java.time.Instant

// Public request DTOs

class SaveTeamRequest {
    @NotNull
    @field:Schema(
        description = "Ordered list of 1..3 owned monster UUIDs forming the active team.",
        required = true,
        nullable = false,
        minItems = 1,
        maxItems = 3,
    )
    var monsterIds: List<String>? = null
    var expectedVersion: Long? = null
}

// Internal request DTOs

class GrantStartersRequest {
    @NotBlank
    @field:Schema(required = true, nullable = false)
    var playerId: String? = null

    @NotNull
    @field:Schema(description = "Starter species UUID(s) to grant.", required = true, nullable = false, minItems = 1)
    var speciesIds: List<String>? = null
}

class PrevalidatePurchaseRequest {
    @NotBlank
    @field:Schema(required = true, nullable = false)
    var playerId: String? = null

    @NotBlank
    @field:Schema(required = true, nullable = false)
    var ownedMonsterId: String? = null

    @NotBlank
    @field:Schema(description = "Purchase operation type", required = true, nullable = false, enumeration = ["HEAL", "LEVEL_UPGRADE"])
    var operationType: String? = null

    var healAmount: Int? = null
    var expectedCurrentLevel: Int? = null
}

class ApplyHealPurchaseRequest {
    @NotBlank
    @field:Schema(required = true, nullable = false)
    var playerId: String? = null

    @NotBlank
    @field:Schema(required = true, nullable = false)
    var ownedMonsterId: String? = null

    @NotNull
    @Min(1)
    @field:Schema(required = true, nullable = false)
    var healAmount: Int? = null
}

class ApplyLevelUpgradeRequest {
    @NotBlank
    @field:Schema(required = true, nullable = false)
    var playerId: String? = null

    @NotBlank
    @field:Schema(required = true, nullable = false)
    var ownedMonsterId: String? = null

    var expectedCurrentLevel: Int? = null
}

class BattleMonsterOutcomeDto {
    @NotBlank
    @field:Schema(required = true, nullable = false)
    var ownedMonsterId: String? = null

    @NotNull
    @Min(0)
    @field:Schema(required = true, nullable = false)
    var remainingHp: Int? = null
}

class DefeatedOpponentDto {
    @NotBlank
    @field:Schema(required = true, nullable = false)
    var speciesId: String? = null

    @NotNull
    @Min(1)
    @field:Schema(required = true, nullable = false)
    var level: Int? = null
}

class ApplyEncounterConsequencesRequest {
    @NotBlank
    @field:Schema(required = true, nullable = false)
    var playerId: String? = null

    @NotBlank
    @field:Schema(required = true, nullable = false)
    var encounterId: String? = null

    @NotBlank
    @field:Schema(
        description = "Authoritative encounter outcome",
        required = true,
        nullable = false,
        enumeration = ["VICTORY", "DEFEAT", "FLIGHT"],
    )
    var outcome: String? = null

    @NotNull
    @Valid
    @field:Schema(
        description = "Post-battle HP state of the 1..3 active team monsters",
        required = true,
        nullable = false,
        minItems = 1,
        maxItems = 3,
    )
    var teamMonsters: List<BattleMonsterOutcomeDto>? = null

    var knockedOutOrder: List<String>? = null

    var flightPenaltyMonsterId: String? = null

    @Valid
    var defeatedOpponent: DefeatedOpponentDto? = null
}

class ValidateTeamRequest {
    @NotBlank
    @field:Schema(required = true, nullable = false)
    var playerId: String? = null
    var expectedVersion: Long? = null
    var lastCompletedEncounterId: String? = null
}

// Response DTOs

data class MonsterAbilityResponse(
    val id: String,
    val code: String,
    val name: String,
    @field:Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"])
    val type: String,
    val power: Int,
    val accuracy: Int,
    val description: String,
)

data class OwnedMonsterResponse(
    val id: String,
    val playerId: String,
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
    @field:Schema(enumeration = ["AVAILABLE", "KNOCKED_DOWN"])
    val status: String,
    val inTeam: Boolean,
    val teamSlotPosition: Int?,
    val abilities: List<MonsterAbilityResponse>,
    val acquiredAt: Instant,
    val updatedAt: Instant,
)

data class RosterResponse(
    val monsters: List<OwnedMonsterResponse>,
    val totalCount: Int,
    val availableCount: Int,
    val knockedDownCount: Int,
)

data class TeamSlotResponse(
    val slotPosition: Int,
    val monster: OwnedMonsterResponse,
)

data class TeamResponse(
    val teamId: String?,
    val playerId: String,
    val version: Long,
    val valid: Boolean,
    val validationErrors: List<String>,
    @field:Schema(description = "Ordered active team slots (up to 3)", maxItems = 3)
    val slots: List<TeamSlotResponse>,
    val updatedAt: Instant?,
)

data class GrantStartersResponse(
    val operationId: String,
    val playerId: String,
    val monsters: List<OwnedMonsterResponse>,
)

data class PurchasePrevalidationResponse(
    val eligible: Boolean,
    val ownedMonsterId: String,
    val currentLevel: Int,
    val currentHp: Int,
    val maxHp: Int,
)

data class PurchaseHealResponse(
    val operationId: String,
    val playerId: String,
    val healedAmount: Int,
    val monster: OwnedMonsterResponse,
)

data class PurchaseLevelUpgradeResponse(
    val operationId: String,
    val playerId: String,
    val previousLevel: Int,
    val monster: OwnedMonsterResponse,
)

data class UpgradedMonsterResponse(
    val id: String,
    val playerId: String,
    val speciesId: String,
    val speciesCode: String,
    val speciesName: String,
    @field:Schema(enumeration = ["FIRE", "WATER", "GRASS", "ELECTRIC", "EARTH", "ICE", "NORMAL"])
    val elementType: String,
    val imageUrl: String,
    val level: Int,
    val previousLevel: Int?,
    val currentHp: Int,
    val maxHp: Int,
    val attack: Int,
    val speed: Int,
    @field:Schema(enumeration = ["AVAILABLE", "KNOCKED_DOWN"])
    val status: String,
    val inTeam: Boolean,
    val teamSlotPosition: Int?,
    val abilities: List<MonsterAbilityResponse>,
    val acquiredAt: Instant,
    val updatedAt: Instant,
)

data class EncounterConsequencesResponse(
    val operationId: String,
    val encounterId: String,
    val playerId: String,
    @field:Schema(enumeration = ["VICTORY", "DEFEAT", "FLIGHT"])
    val outcome: String,
    @field:Schema(enumeration = ["NONE", "ACQUIRED", "UPGRADED", "DUPLICATE_BONUS_ELIGIBLE"])
    val acquisitionOutcome: String,
    val acquiredMonster: OwnedMonsterResponse?,
    val upgradedMonster: UpgradedMonsterResponse?,
    val duplicateSpeciesId: String?,
    val lostMonsterIds: List<String>,
    val knockedDownMonsters: List<OwnedMonsterResponse>,
    val updatedTeamMonsters: List<OwnedMonsterResponse>,
)
