package it.uni.monstertamer.encounter.application.result

import it.uni.monstertamer.encounter.domain.model.BattleMonster
import it.uni.monstertamer.encounter.domain.model.Encounter
import it.uni.monstertamer.encounter.domain.model.EncounterActionRecord
import it.uni.monstertamer.encounter.domain.model.EncounterOptionSet
import it.uni.monstertamer.encounter.domain.model.EncounterPhase
import it.uni.monstertamer.encounter.domain.model.EncounterStatus
import it.uni.monstertamer.encounter.domain.model.OpponentBattleState
import it.uni.monstertamer.encounter.domain.model.OpponentSnapshot
import it.uni.monstertamer.encounter.domain.model.TeamMemberSnapshot
import it.uni.monstertamer.encounter.domain.model.TurnSummary
import java.time.Instant
import java.util.UUID

data class EncounterOptionsResult(
    val optionGenerationId: UUID,
    val playerId: UUID,
    val teamVersion: Long,
    val teamHarmonicLevel: Int,
    val options: List<OpponentSnapshot>,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    companion object {
        fun from(optionSet: EncounterOptionSet, teamHarmonicLevel: Int): EncounterOptionsResult = EncounterOptionsResult(
            optionGenerationId = optionSet.id,
            playerId = optionSet.playerId,
            teamVersion = optionSet.teamVersion,
            teamHarmonicLevel = teamHarmonicLevel,
            options = listOf(optionSet.opponent),
            createdAt = optionSet.createdAt,
            updatedAt = optionSet.updatedAt,
        )
    }
}

data class ImmediateOutcomeResult(
    val outcome: EncounterStatus,
    val completedAt: Instant,
    val totalTurns: Int,
    val threshold: Int,
    val flightPenaltyMonsterId: UUID?,
    val settlementQueued: Boolean,
)

data class EncounterResult(
    val encounterId: UUID,
    val playerId: UUID,
    val optionGenerationId: UUID,
    val status: EncounterStatus,
    val phase: EncounterPhase,
    val version: Long,
    val turnNumber: Int,
    val threshold: Int,
    val activeMonsterId: UUID,
    val flightPenaltyMonsterId: UUID?,
    val teamMonsters: List<BattleMonster>,
    val opponent: OpponentBattleState,
    val teamSnapshot: List<TeamMemberSnapshot>,
    val lastTurnSummary: TurnSummary?,
    val immediateResult: ImmediateOutcomeResult?,
    val startedAt: Instant,
    val updatedAt: Instant,
    val completedAt: Instant?,
) {
    companion object {
        fun from(encounter: Encounter): EncounterResult = EncounterResult(
            encounterId = encounter.id,
            playerId = encounter.playerId,
            optionGenerationId = encounter.optionSetId,
            status = encounter.status,
            phase = encounter.phase,
            version = encounter.version,
            turnNumber = encounter.turnNumber,
            threshold = encounter.threshold,
            activeMonsterId = encounter.activeMonsterId,
            flightPenaltyMonsterId = encounter.flightPenaltyMonsterId,
            teamMonsters = encounter.teamMonsters.sortedBy { it.slotPosition },
            opponent = encounter.opponent,
            teamSnapshot = encounter.teamSnapshot.sortedBy { it.slotPosition },
            lastTurnSummary = encounter.lastTurnSummary,
            immediateResult = if (encounter.status.terminal && encounter.completedAt != null) {
                ImmediateOutcomeResult(
                    outcome = encounter.status,
                    completedAt = encounter.completedAt,
                    totalTurns = encounter.turnNumber,
                    threshold = encounter.threshold,
                    flightPenaltyMonsterId = encounter.flightPenaltyMonsterId,
                    settlementQueued = true,
                )
            } else {
                null
            },
            startedAt = encounter.startedAt,
            updatedAt = encounter.updatedAt,
            completedAt = encounter.completedAt,
        )
    }
}

data class ActiveEncounterResult(
    val active: Boolean,
    val encounter: EncounterResult?,
)

data class ExecuteEncounterActionResult(
    val commandId: UUID,
    val sequenceNumber: Int,
    val actionAppliedAt: Instant,
    val turnSummary: TurnSummary,
    val encounter: EncounterResult,
)

data class EncounterActionLogResult(
    val encounterId: UUID,
    val actions: List<EncounterActionRecord>,
)
