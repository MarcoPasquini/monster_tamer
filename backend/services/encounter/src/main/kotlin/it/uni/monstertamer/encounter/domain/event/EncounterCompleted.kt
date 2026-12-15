package it.uni.monstertamer.encounter.domain.event

import it.uni.monstertamer.encounter.domain.model.EncounterStatus
import it.uni.monstertamer.encounter.domain.model.OpponentSnapshot
import it.uni.monstertamer.encounter.domain.model.TeamMemberSnapshot
import java.time.Instant
import java.util.UUID

data class TeamMonsterFinalHp(
    val ownedMonsterId: UUID,
    val remainingHp: Int,
)

data class DefeatedOpponentFact(
    val speciesId: UUID,
    val level: Int,
)

data class EncounterCompleted(
    val encounterId: UUID,
    val playerId: UUID,
    val outcome: EncounterStatus,
    val completedAt: Instant,
    val totalTurns: Int,
    val threshold: Int,
    val teamMonsters: List<TeamMonsterFinalHp>,
    val knockedOutOrder: List<UUID> = emptyList(),
    val flightPenaltyMonsterId: UUID?,
    val defeatedOpponent: DefeatedOpponentFact?,
    val teamSnapshot: List<TeamMemberSnapshot>,
    val opponentSnapshot: OpponentSnapshot,
)
