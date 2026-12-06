package it.uni.monstertamer.encounter.domain.policy

import it.uni.monstertamer.encounter.domain.model.AbilitySnapshot
import it.uni.monstertamer.encounter.domain.model.ElementType
import it.uni.monstertamer.encounter.domain.model.TypeEffectivenessLookup

data class DamageOutcome(
    val hit: Boolean,
    val damage: Int,
    val effectivenessBasisPoints: Int,
    val stabApplied: Boolean,
) {
    val effectivenessMultiplier: Double
        get() = effectivenessBasisPoints.toDouble() / PERCENT_DIVISOR

    companion object {
        private const val PERCENT_DIVISOR = 100.0
    }
}

object DamageCalculator {
    const val STAB_BASIS_POINTS = 125L
    const val NO_STAB_BASIS_POINTS = 100L
    private const val POWER_SCALE_DIVISOR = 50L
    private const val BASIS_POINTS_DIVISOR = 100L
    private const val MIN_ROLL = 1
    private const val MAX_ROLL = 100

    fun calculate(
        attackerAttack: Int,
        attackerType: ElementType,
        defenderType: ElementType,
        ability: AbilitySnapshot,
        typeEffectiveness: TypeEffectivenessLookup,
        randomSource: DomainRandomSource,
    ): DamageOutcome {
        require(attackerAttack > 0) { "attackerAttack must be positive, was $attackerAttack" }
        val effectivenessBp = typeEffectiveness.multiplierBasisPoints(ability.type, defenderType)
        val stabApplied = ability.type == attackerType
        val accuracyRoll = randomSource.nextIntInclusive(MIN_ROLL, MAX_ROLL)
        if (accuracyRoll > ability.accuracy) {
            return DamageOutcome(
                hit = false,
                damage = 0,
                effectivenessBasisPoints = effectivenessBp,
                stabApplied = stabApplied,
            )
        }
        val stabBp = if (stabApplied) STAB_BASIS_POINTS else NO_STAB_BASIS_POINTS
        val numerator = attackerAttack.toLong() * ability.power.toLong() * effectivenessBp.toLong() * stabBp
        val denominator = POWER_SCALE_DIVISOR * BASIS_POINTS_DIVISOR * BASIS_POINTS_DIVISOR
        val damage = maxOf(1, (numerator / denominator).toInt())
        return DamageOutcome(
            hit = true,
            damage = damage,
            effectivenessBasisPoints = effectivenessBp,
            stabApplied = stabApplied,
        )
    }
}
