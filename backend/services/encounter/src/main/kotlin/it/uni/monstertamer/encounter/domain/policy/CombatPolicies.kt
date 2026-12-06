package it.uni.monstertamer.encounter.domain.policy

import it.uni.monstertamer.encounter.domain.exception.DomainValidationException
import it.uni.monstertamer.encounter.domain.model.AbilitySnapshot
import it.uni.monstertamer.encounter.domain.model.CombatSide
import java.util.UUID

object TurnOrderPolicy {
    /**
     * Higher speed acts first; ties resolve deterministically in favor of the player.
     */
    fun determineFirstActor(playerSpeed: Int, opponentSpeed: Int): CombatSide {
        require(playerSpeed > 0 && opponentSpeed > 0) {
            "Combat speeds must be positive (player=$playerSpeed, opponent=$opponentSpeed)"
        }
        return if (playerSpeed >= opponentSpeed) CombatSide.PLAYER else CombatSide.OPPONENT
    }
}

object OpponentAiPolicy {
    fun chooseAbility(
        abilities: List<AbilitySnapshot>,
        randomSource: DomainRandomSource,
    ): AbilitySnapshot {
        if (abilities.isEmpty()) {
            throw DomainValidationException("Opponent must have at least one ability", "opponent.abilities")
        }
        val index = randomSource.nextInt(abilities.size)
        return abilities[index]
    }
}

data class FlightResolution(
    val penaltyTriggered: Boolean,
    val flightPenaltyMonsterId: UUID?,
)

object FlightPenaltyPolicy {
    const val DEFAULT_PENALTY_CHANCE_PERCENT = 58
    private const val MIN_ROLL = 1
    private const val MAX_ROLL = 100

    fun resolve(
        orderedLivingTeamMonsterIds: List<UUID>,
        penaltyChancePercent: Int = DEFAULT_PENALTY_CHANCE_PERCENT,
        randomSource: DomainRandomSource,
    ): FlightResolution {
        if (orderedLivingTeamMonsterIds.isEmpty()) {
            throw DomainValidationException(
                "At least one living monster must exist when resolving flight",
                "livingTeamMonsterIds",
            )
        }
        if (penaltyChancePercent !in 0..MAX_ROLL) {
            throw DomainValidationException(
                "Flight penalty chance must be between 0 and $MAX_ROLL, was $penaltyChancePercent",
                "penaltyChancePercent",
            )
        }
        if (penaltyChancePercent == 0) {
            return FlightResolution(penaltyTriggered = false, flightPenaltyMonsterId = null)
        }
        val roll = randomSource.nextIntInclusive(MIN_ROLL, MAX_ROLL)
        if (roll > penaltyChancePercent) {
            return FlightResolution(penaltyTriggered = false, flightPenaltyMonsterId = null)
        }
        val selectedIndex = randomSource.nextInt(orderedLivingTeamMonsterIds.size)
        return FlightResolution(
            penaltyTriggered = true,
            flightPenaltyMonsterId = orderedLivingTeamMonsterIds[selectedIndex],
        )
    }
}
