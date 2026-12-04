package it.uni.monstertamer.catalog.domain.model

import it.uni.monstertamer.catalog.domain.exception.DomainValidationException

data class TypeEffectiveness(
    val attackingType: ElementType,
    val defendingType: ElementType,
    val multiplier: Double,
) {
    init {
        if (multiplier !in ALLOWED_MULTIPLIERS) {
            throw DomainValidationException(
                "Type effectiveness multiplier must be one of $ALLOWED_MULTIPLIERS, was $multiplier",
                "multiplier",
            )
        }
    }

    companion object {
        val ALLOWED_MULTIPLIERS: Set<Double> = setOf(0.5, 1.0, 2.0)
    }
}
