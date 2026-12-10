package it.uni.monstertamer.collection.domain.policy

import it.uni.monstertamer.collection.domain.exception.DomainRuleException
import it.uni.monstertamer.collection.domain.model.AcquisitionOutcome
import it.uni.monstertamer.collection.domain.model.DefeatOutcome
import it.uni.monstertamer.collection.domain.model.OwnedMonster
import it.uni.monstertamer.collection.domain.model.Team
import it.uni.monstertamer.collection.domain.model.VictoryAcquisitionDecision
import java.util.UUID

data class TeamAssessment(
    val valid: Boolean,
    val validationErrors: List<String>,
)

object TeamValidationPolicy {
    const val ERR_TEAM_EMPTY = "TEAM_EMPTY"
    const val ERR_TEAM_TOO_LARGE = "TEAM_TOO_LARGE"
    const val ERR_TEAM_DUPLICATE_MONSTER = "TEAM_DUPLICATE_MONSTER"
    const val ERR_TEAM_MONSTER_MISSING = "TEAM_MONSTER_NOT_FOUND"
    const val ERR_TEAM_MONSTER_INELIGIBLE = "TEAM_MONSTER_INELIGIBLE"

    fun validateSelection(
        requestedMonsterIds: List<UUID>,
        monstersById: Map<UUID, OwnedMonster>,
    ): List<OwnedMonster> {
        if (requestedMonsterIds.isEmpty()) {
            throw DomainRuleException(
                code = ERR_TEAM_EMPTY,
                title = "Team cannot be saved",
                message = "Select at least one monster for your active team",
            )
        }
        if (requestedMonsterIds.size > Team.MAX_TEAM_SIZE) {
            throw DomainRuleException(
                code = ERR_TEAM_TOO_LARGE,
                title = "Team cannot be saved",
                message = "A team can contain at most ${Team.MAX_TEAM_SIZE} monsters",
            )
        }
        if (requestedMonsterIds.distinct().size != requestedMonsterIds.size) {
            throw DomainRuleException(
                code = ERR_TEAM_DUPLICATE_MONSTER,
                title = "Team cannot be saved",
                message = "Duplicate monsters are not allowed in a team",
            )
        }
        return requestedMonsterIds.map { monsterId ->
            val monster = monstersById[monsterId]
                ?: throw DomainRuleException(
                    code = ERR_TEAM_MONSTER_MISSING,
                    title = "Team cannot be saved",
                    message = "Owned monster '$monsterId' was not found",
                )
            if (!monster.isEligibleForTeam()) {
                throw DomainRuleException(
                    code = ERR_TEAM_MONSTER_INELIGIBLE,
                    title = "Team cannot be saved",
                    message = "The selected team contains a knocked-down monster ('$monsterId')",
                )
            }
            monster
        }
    }

    fun assess(team: Team?, monstersById: Map<UUID, OwnedMonster>): TeamAssessment {
        if (team == null || team.slots.isEmpty()) {
            return TeamAssessment(valid = false, validationErrors = listOf(ERR_TEAM_EMPTY))
        }
        val errors = mutableListOf<String>()
        val orderedSlots = team.orderedSlots()
        if (orderedSlots.size > Team.MAX_TEAM_SIZE) {
            errors.add(ERR_TEAM_TOO_LARGE)
        }
        if (orderedSlots.distinctBy { it.ownedMonsterId }.size != orderedSlots.size) {
            errors.add(ERR_TEAM_DUPLICATE_MONSTER)
        }
        for (slot in orderedSlots) {
            val monster = monstersById[slot.ownedMonsterId]
            if (monster == null) {
                errors.add(ERR_TEAM_MONSTER_MISSING)
            } else if (!monster.isEligibleForTeam()) {
                errors.add(ERR_TEAM_MONSTER_INELIGIBLE)
            }
        }
        val distinctErrors = errors.distinct()
        return TeamAssessment(valid = distinctErrors.isEmpty(), validationErrors = distinctErrors)
    }
}

object DefeatConsequencePolicy {
    const val PROTECTED_COLLECTION_SIZE = 3

    fun decideOnZeroHp(currentCollectionSize: Int): DefeatOutcome =
        if (currentCollectionSize > PROTECTED_COLLECTION_SIZE) {
            DefeatOutcome.PERMANENT_LOSS
        } else {
            DefeatOutcome.KNOCKDOWN
        }

    fun decideOnFlightPenalty(currentCollectionSize: Int): DefeatOutcome =
        if (currentCollectionSize > PROTECTED_COLLECTION_SIZE) {
            DefeatOutcome.PERMANENT_LOSS
        } else {
            DefeatOutcome.KNOCKDOWN
        }
}

object AcquisitionPolicy {
    fun decide(existingOfSpecies: OwnedMonster?, defeatedOpponentLevel: Int): VictoryAcquisitionDecision =
        when {
            existingOfSpecies == null -> VictoryAcquisitionDecision.ACQUIRE_NEW
            existingOfSpecies.level < defeatedOpponentLevel -> VictoryAcquisitionDecision.UPGRADE_EXISTING
            else -> VictoryAcquisitionDecision.DUPLICATE_BONUS_ELIGIBLE
        }

    fun toOutcome(decision: VictoryAcquisitionDecision): AcquisitionOutcome =
        when (decision) {
            VictoryAcquisitionDecision.ACQUIRE_NEW -> AcquisitionOutcome.ACQUIRED
            VictoryAcquisitionDecision.UPGRADE_EXISTING -> AcquisitionOutcome.UPGRADED
            VictoryAcquisitionDecision.DUPLICATE_BONUS_ELIGIBLE -> AcquisitionOutcome.DUPLICATE_BONUS_ELIGIBLE
        }
}
