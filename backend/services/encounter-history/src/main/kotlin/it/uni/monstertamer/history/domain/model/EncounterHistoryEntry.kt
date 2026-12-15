package it.uni.monstertamer.history.domain.model

import it.uni.monstertamer.history.domain.exception.DomainValidationException
import java.time.Instant
import java.util.UUID

data class EncounterHistoryEntry(
    val id: UUID,
    val encounterId: UUID,
    val settlementId: UUID,
    val playerId: UUID,
    val outcome: EncounterOutcome,
    val completedAt: Instant,
    val settledAt: Instant,
    val recordedAt: Instant,
    val totalTurns: Int,
    val threshold: Int,
    val opponent: OpponentSnapshot,
    val team: List<TeamMemberSnapshot>,
    val rewards: RewardSummary,
    val consequences: ConsequenceSummary,
) {
    init {
        if (totalTurns < 1) {
            throw DomainValidationException("totalTurns must be >= 1", "totalTurns")
        }
        if (threshold < 0) {
            throw DomainValidationException("threshold must be >= 0", "threshold")
        }
        if (opponent.threshold != threshold) {
            throw DomainValidationException(
                "opponent.threshold (${opponent.threshold}) must match threshold ($threshold)",
                "threshold",
            )
        }
        validateTeam()
        validateOutcomeConsistency()
        validateConsequencesReferenceTeam()
    }

    fun isOwnedBy(requestingPlayerId: UUID): Boolean = playerId == requestingPlayerId

    private fun validateTeam() {
        if (team.size !in TeamMemberSnapshot.MIN_SLOT..TeamMemberSnapshot.MAX_SLOT) {
            throw DomainValidationException(
                "Encounter team must contain between ${TeamMemberSnapshot.MIN_SLOT} and ${TeamMemberSnapshot.MAX_SLOT} monsters",
                "team",
            )
        }
        val slotPositions = team.map { it.slotPosition }
        if (slotPositions.size != slotPositions.toSet().size) {
            throw DomainValidationException("Encounter team slot positions must be unique", "team")
        }
        val monsterIds = team.map { it.ownedMonsterId }
        if (monsterIds.size != monsterIds.toSet().size) {
            throw DomainValidationException("Encounter team monsters must be distinct", "team")
        }
    }

    private fun validateOutcomeConsistency() {
        if (outcome != EncounterOutcome.VICTORY) {
            if (rewards.totalCoins != 0L || rewards.baseCoins != 0L || rewards.duplicateBonusCoins != 0L) {
                throw DomainValidationException(
                    "Non-victory outcome $outcome must not include coin rewards",
                    "rewards",
                )
            }
            if (consequences.acquisitionOutcome != AcquisitionOutcome.NONE) {
                throw DomainValidationException(
                    "Non-victory outcome $outcome must have acquisitionOutcome NONE",
                    "consequences.acquisitionOutcome",
                )
            }
        } else if (consequences.acquisitionOutcome != AcquisitionOutcome.DUPLICATE_BONUS_ELIGIBLE &&
            rewards.duplicateBonusCoins != 0L
        ) {
            throw DomainValidationException(
                "duplicateBonusCoins must be 0 when acquisitionOutcome is ${consequences.acquisitionOutcome}",
                "rewards.duplicateBonusCoins",
            )
        }
    }

    private fun validateConsequencesReferenceTeam() {
        val teamMonsterIds = team.map { it.ownedMonsterId }.toSet()
        for (lost in consequences.lostMonsters) {
            if (lost.ownedMonsterId !in teamMonsterIds) {
                throw DomainValidationException(
                    "Lost monster ${lost.ownedMonsterId} must belong to the encounter team",
                    "consequences.lostMonsters",
                )
            }
        }
        for (knockedDown in consequences.knockedDownMonsters) {
            if (knockedDown.ownedMonsterId !in teamMonsterIds) {
                throw DomainValidationException(
                    "Knocked-down monster ${knockedDown.ownedMonsterId} must belong to the encounter team",
                    "consequences.knockedDownMonsters",
                )
            }
        }
    }

    companion object {
        @Suppress("LongParameterList")
        fun record(
            id: UUID,
            encounterId: UUID,
            settlementId: UUID,
            playerId: UUID,
            outcome: EncounterOutcome,
            completedAt: Instant,
            settledAt: Instant,
            recordedAt: Instant,
            totalTurns: Int,
            threshold: Int,
            opponent: OpponentSnapshot,
            team: List<TeamMemberSnapshot>,
            rewards: RewardSummary,
            consequences: ConsequenceSummary,
        ): EncounterHistoryEntry = EncounterHistoryEntry(
            id = id,
            encounterId = encounterId,
            settlementId = settlementId,
            playerId = playerId,
            outcome = outcome,
            completedAt = completedAt,
            settledAt = settledAt,
            recordedAt = recordedAt,
            totalTurns = totalTurns,
            threshold = threshold,
            opponent = opponent,
            team = team.sortedBy { it.slotPosition },
            rewards = rewards,
            consequences = consequences,
        )
    }
}
