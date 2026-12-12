package it.uni.monstertamer.history.application.command

import it.uni.monstertamer.history.domain.model.ConsequenceSummary
import it.uni.monstertamer.history.domain.model.EncounterOutcome
import it.uni.monstertamer.history.domain.model.OpponentSnapshot
import it.uni.monstertamer.history.domain.model.RewardSummary
import it.uni.monstertamer.history.domain.model.TeamMemberSnapshot
import java.time.Instant
import java.util.UUID

data class RecordEncounterHistoryCommand(
    val eventId: UUID,
    val eventType: String,
    val eventVersion: Int,
    val occurredAt: Instant,
    val correlationId: String?,
    val causationId: String?,
    val settlementId: UUID,
    val encounterId: UUID,
    val playerId: UUID,
    val outcome: EncounterOutcome,
    val completedAt: Instant,
    val settledAt: Instant,
    val totalTurns: Int,
    val threshold: Int,
    val opponent: OpponentSnapshot,
    val team: List<TeamMemberSnapshot>,
    val rewards: RewardSummary,
    val consequences: ConsequenceSummary,
)
