package it.uni.monstertamer.encounter.domain.model

import java.time.Instant
import java.util.UUID

sealed interface PlayerAction {
    val type: ActionType

    data class Attack(val abilityId: UUID) : PlayerAction {
        override val type: ActionType = ActionType.ATTACK
    }

    data class Switch(val targetOwnedMonsterId: UUID) : PlayerAction {
        override val type: ActionType = ActionType.SWITCH
    }

    data object Flight : PlayerAction {
        override val type: ActionType = ActionType.FLIGHT
    }
}

sealed interface TurnStepEvent {
    val stepType: String

    data class MonsterSwitched(
        val previousMonsterId: UUID,
        val newActiveMonsterId: UUID,
        val forced: Boolean,
    ) : TurnStepEvent {
        override val stepType: String = "MONSTER_SWITCHED"
    }

    data class AttackExecuted(
        val actor: CombatSide,
        val attackerMonsterId: UUID?,
        val attackerSpeciesId: UUID,
        val abilityId: UUID,
        val abilityName: String,
        val abilityType: ElementType,
        val hit: Boolean,
        val damageDealt: Int,
        val effectivenessMultiplier: Double,
        val stabApplied: Boolean,
        val defenderRemainingHp: Int,
        val defenderKnockedOut: Boolean,
    ) : TurnStepEvent {
        override val stepType: String = "ATTACK_EXECUTED"
    }

    data class FlightResolved(
        val penaltyTriggered: Boolean,
        val flightPenaltyMonsterId: UUID?,
    ) : TurnStepEvent {
        override val stepType: String = "FLIGHT_RESOLVED"
    }
}

data class TurnSummary(
    val sequenceNumber: Int,
    val turnNumber: Int,
    val actionType: ActionType,
    val events: List<TurnStepEvent>,
    val resultingStatus: EncounterStatus,
    val resultingPhase: EncounterPhase,
)

data class ActionResultSnapshot(
    val status: EncounterStatus,
    val phase: EncounterPhase,
    val version: Long,
    val turnNumber: Int,
    val activeMonsterId: UUID,
    val flightPenaltyMonsterId: UUID?,
    val teamMonsters: List<BattleMonster>,
    val opponentCurrentHp: Int,
    val updatedAt: Instant,
    val completedAt: Instant?,
)

data class EncounterActionRecord(
    val id: UUID,
    val encounterId: UUID,
    val sequenceNumber: Int,
    val commandId: UUID,
    val idempotencyKey: String?,
    val requestFingerprint: String,
    val action: PlayerAction,
    val summary: TurnSummary,
    val stateAfterAction: ActionResultSnapshot,
    val createdAt: Instant,
)
