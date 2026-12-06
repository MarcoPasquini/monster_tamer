package it.uni.monstertamer.encounter.domain.model

import it.uni.monstertamer.encounter.domain.exception.DomainValidationException
import it.uni.monstertamer.stats.BaseStats
import java.util.UUID

data class AbilitySnapshot(
    val id: UUID,
    val code: String,
    val name: String,
    val type: ElementType,
    val power: Int,
    val accuracy: Int,
    val description: String,
) {
    init {
        if (code.isBlank()) {
            throw DomainValidationException("Ability code must not be blank", "ability.code")
        }
        if (name.isBlank()) {
            throw DomainValidationException("Ability name must not be blank", "ability.name")
        }
        if (power <= 0) {
            throw DomainValidationException("Ability power must be positive", "ability.power")
        }
        if (accuracy !in MIN_ACCURACY..MAX_ACCURACY) {
            throw DomainValidationException(
                "Ability accuracy must be between $MIN_ACCURACY and $MAX_ACCURACY",
                "ability.accuracy",
            )
        }
    }

    companion object {
        const val MIN_ACCURACY = 1
        const val MAX_ACCURACY = 100
    }
}

data class SpeciesCatalogSnapshot(
    val id: UUID,
    val code: String,
    val name: String,
    val type: ElementType,
    val description: String,
    val imageUrl: String,
    val baseStats: BaseStats,
    val abilities: List<AbilitySnapshot>,
) {
    init {
        if (code.isBlank()) {
            throw DomainValidationException("Species code must not be blank", "species.code")
        }
        if (name.isBlank()) {
            throw DomainValidationException("Species name must not be blank", "species.name")
        }
        if (imageUrl.isBlank()) {
            throw DomainValidationException("Species imageUrl must not be blank", "species.imageUrl")
        }
        if (abilities.isEmpty()) {
            throw DomainValidationException("Species must define at least one ability", "species.abilities")
        }
        if (abilities.distinctBy { it.id }.size != abilities.size) {
            throw DomainValidationException("Species abilities must be distinct", "species.abilities")
        }
    }
}

class TypeEffectivenessLookup(entries: Map<Pair<ElementType, ElementType>, Int>) {
    private val basisPointsByPair: Map<Pair<ElementType, ElementType>, Int>

    init {
        val expectedSize = ElementType.entries.size * ElementType.entries.size
        if (entries.size != expectedSize) {
            throw DomainValidationException(
                "Type effectiveness matrix must contain $expectedSize pairs, found ${entries.size}",
                "typeEffectiveness",
            )
        }
        for ((pair, bp) in entries) {
            if (bp !in ALLOWED_BASIS_POINTS) {
                throw DomainValidationException(
                    "Invalid multiplier basis points $bp for ${pair.first}->${pair.second}",
                    "typeEffectiveness",
                )
            }
        }
        basisPointsByPair = entries.toMap()
    }

    fun multiplierBasisPoints(attackingType: ElementType, defendingType: ElementType): Int =
        basisPointsByPair.getValue(attackingType to defendingType)

    fun toSnapshotMap(): Map<Pair<ElementType, ElementType>, Int> = basisPointsByPair

    companion object {
        const val NOT_VERY_EFFECTIVE_BP = 50
        const val NEUTRAL_BP = 100
        const val SUPER_EFFECTIVE_BP = 200
        private val ALLOWED_BASIS_POINTS = setOf(NOT_VERY_EFFECTIVE_BP, NEUTRAL_BP, SUPER_EFFECTIVE_BP)

        fun fromMultipliers(multipliers: Map<Pair<ElementType, ElementType>, Double>): TypeEffectivenessLookup {
            val mapped = LinkedHashMap<Pair<ElementType, ElementType>, Int>(multipliers.size)
            for ((pair, mult) in multipliers) {
                val bp = when (mult) {
                    0.5 -> NOT_VERY_EFFECTIVE_BP
                    1.0 -> NEUTRAL_BP
                    2.0 -> SUPER_EFFECTIVE_BP
                    else -> throw DomainValidationException(
                        "Unsupported type effectiveness multiplier $mult",
                        "typeEffectiveness",
                    )
                }
                mapped[pair] = bp
            }
            return TypeEffectivenessLookup(mapped)
        }
    }
}
