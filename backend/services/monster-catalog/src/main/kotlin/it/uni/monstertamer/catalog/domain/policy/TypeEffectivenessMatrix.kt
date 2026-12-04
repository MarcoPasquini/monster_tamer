package it.uni.monstertamer.catalog.domain.policy

import it.uni.monstertamer.catalog.domain.exception.DomainValidationException
import it.uni.monstertamer.catalog.domain.model.ElementType
import it.uni.monstertamer.catalog.domain.model.TypeEffectiveness

/**
 * Validated complete elemental effectiveness matrix mapping every (attackingType, defendingType) pair
 * to its deterministic damage multiplier.
 */
class TypeEffectivenessMatrix(entries: List<TypeEffectiveness>) {
    private val lookup: Map<Pair<ElementType, ElementType>, TypeEffectiveness>

    init {
        val indexed = LinkedHashMap<Pair<ElementType, ElementType>, TypeEffectiveness>(entries.size)
        for (entry in entries) {
            val key = entry.attackingType to entry.defendingType
            if (indexed.containsKey(key)) {
                throw DomainValidationException(
                    "Duplicate type effectiveness entry for ${entry.attackingType} -> ${entry.defendingType}",
                    "typeEffectiveness",
                )
            }
            indexed[key] = entry
        }
        val expectedSize = ElementType.entries.size * ElementType.entries.size
        if (indexed.size != expectedSize) {
            throw DomainValidationException(
                "Type effectiveness matrix is incomplete: expected $expectedSize entries, found ${indexed.size}",
                "typeEffectiveness",
            )
        }
        lookup = indexed
    }

    fun multiplier(attackingType: ElementType, defendingType: ElementType): Double =
        lookup.getValue(attackingType to defendingType).multiplier

    fun filter(
        attackingType: ElementType? = null,
        defendingType: ElementType? = null,
    ): List<TypeEffectiveness> = ElementType.entries.flatMap { attacker ->
        ElementType.entries.mapNotNull { defender ->
            val entry = lookup.getValue(attacker to defender)
            if ((attackingType == null || entry.attackingType == attackingType) &&
                (defendingType == null || entry.defendingType == defendingType)
            ) {
                entry
            } else {
                null
            }
        }
    }

    fun allEntries(): List<TypeEffectiveness> = filter()
}
