package it.uni.monstertamer.catalog.domain.policy

import it.uni.monstertamer.catalog.domain.exception.DomainValidationException
import it.uni.monstertamer.catalog.domain.model.ElementType
import it.uni.monstertamer.catalog.domain.model.TypeEffectiveness
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class TypeEffectivenessMatrixTest {
    private fun completeEntries(): List<TypeEffectiveness> = ElementType.entries.flatMap { attacker ->
        ElementType.entries.map { defender ->
            val multiplier = when {
                attacker == ElementType.FIRE && defender == ElementType.GRASS -> 2.0
                attacker == ElementType.FIRE && defender == ElementType.WATER -> 0.5
                else -> 1.0
            }
            TypeEffectiveness(attacker, defender, multiplier)
        }
    }

    @Test
    fun `complete matrix resolves multipliers and supports directional filtering`() {
        val matrix = TypeEffectivenessMatrix(completeEntries())

        assertEquals(ElementType.entries.size * ElementType.entries.size, matrix.allEntries().size)
        assertEquals(2.0, matrix.multiplier(ElementType.FIRE, ElementType.GRASS))
        assertEquals(0.5, matrix.multiplier(ElementType.FIRE, ElementType.WATER))
        assertEquals(1.0, matrix.multiplier(ElementType.NORMAL, ElementType.NORMAL))

        val fireAttacking = matrix.filter(attackingType = ElementType.FIRE)
        assertEquals(ElementType.entries.size, fireAttacking.size)

        val single = matrix.filter(attackingType = ElementType.FIRE, defendingType = ElementType.GRASS)
        assertEquals(1, single.size)
        assertEquals(2.0, single.first().multiplier)
    }

    @Test
    fun `incomplete or duplicate matrix entries are rejected`() {
        val incomplete = completeEntries().dropLast(1)
        assertThrows(DomainValidationException::class.java) {
            TypeEffectivenessMatrix(incomplete)
        }

        val withDuplicate = completeEntries() + TypeEffectiveness(ElementType.FIRE, ElementType.FIRE, 0.5)
        assertThrows(DomainValidationException::class.java) {
            TypeEffectivenessMatrix(withDuplicate)
        }
    }
}
