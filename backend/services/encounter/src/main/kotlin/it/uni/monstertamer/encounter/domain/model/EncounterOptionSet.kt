package it.uni.monstertamer.encounter.domain.model

import it.uni.monstertamer.encounter.domain.exception.DomainRuleException
import java.time.Instant
import java.util.UUID

data class EncounterOptionSet(
    val id: UUID,
    val playerId: UUID,
    val status: OptionSetStatus,
    val lockedSpeciesId: UUID,
    val lockedThreshold: Int,
    val teamLevelsFingerprint: String,
    val teamVersion: Long,
    val opponent: OpponentSnapshot,
    val idempotencyKey: String?,
    val requestFingerprint: String?,
    val createdAt: Instant,
    val updatedAt: Instant,
) {
    fun refreshForTeamLevels(
        newTeamLevelsFingerprint: String,
        newTeamVersion: Long,
        recomputedOpponent: OpponentSnapshot,
        now: Instant,
    ): EncounterOptionSet {
        if (status != OptionSetStatus.PENDING) {
            throw DomainRuleException(
                code = "OPTION_SET_ALREADY_USED",
                title = "Encounter option already consumed",
                message = "Cannot refresh an already consumed encounter option",
            )
        }
        if (recomputedOpponent.speciesId != lockedSpeciesId || recomputedOpponent.threshold != lockedThreshold) {
            throw DomainRuleException(
                code = "PREVIEW_LOCK_VIOLATION",
                title = "Locked preview opponent cannot be rerolled",
                message = "Refreshed preview must retain locked species '$lockedSpeciesId' and threshold $lockedThreshold",
            )
        }
        return copy(
            teamLevelsFingerprint = newTeamLevelsFingerprint,
            teamVersion = newTeamVersion,
            opponent = recomputedOpponent,
            updatedAt = now,
        )
    }

    fun markConsumed(now: Instant): EncounterOptionSet {
        if (status != OptionSetStatus.PENDING) {
            throw DomainRuleException(
                code = "OPTION_SET_ALREADY_USED",
                title = "Encounter option already consumed",
                message = "The selected encounter option has already been used to start an encounter",
            )
        }
        return copy(
            status = OptionSetStatus.CONSUMED,
            updatedAt = now,
        )
    }
}
