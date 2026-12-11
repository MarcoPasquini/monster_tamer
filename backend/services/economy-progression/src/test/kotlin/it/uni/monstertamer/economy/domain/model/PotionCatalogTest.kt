package it.uni.monstertamer.economy.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class PotionCatalogTest {
    @Test
    fun `catalog returns configured tiers without embedding their values`() {
        val catalog = PotionCatalog(
            listOf(
                PotionRule(PotionTier.BASE, 100, 25, "rules-3"),
                PotionRule(PotionTier.PRO, 200, 50, "rules-3"),
                PotionRule(PotionTier.ULTRA, 375, 100, "rules-3"),
            ),
        )

        assertEquals(375, catalog.ruleFor(PotionTier.ULTRA).priceCoins)
        assertEquals(100, catalog.ruleFor(PotionTier.ULTRA).healAmountHp)
        assertEquals(listOf(PotionTier.BASE, PotionTier.PRO, PotionTier.ULTRA), catalog.allRules().map { it.tier })
    }

    @Test
    fun `catalog rejects missing potion tiers`() {
        assertThrows(IllegalArgumentException::class.java) {
            PotionCatalog(listOf(PotionRule(PotionTier.BASE, 100, 25, "rules-1")))
        }
    }

    @Test
    fun `catalog rejects duplicate potion tiers`() {
        assertThrows(IllegalArgumentException::class.java) {
            PotionCatalog(
                listOf(
                    PotionRule(PotionTier.BASE, 100, 25, "rules-1"),
                    PotionRule(PotionTier.BASE, 150, 30, "rules-1"),
                    PotionRule(PotionTier.PRO, 200, 50, "rules-1"),
                    PotionRule(PotionTier.ULTRA, 375, 100, "rules-1"),
                ),
            )
        }
    }

    @Test
    fun `potion rule rejects non-positive values and blank versions`() {
        assertThrows(IllegalArgumentException::class.java) {
            PotionRule(PotionTier.BASE, 0, 25, "rules-1")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PotionRule(PotionTier.BASE, 100, 0, "rules-1")
        }
        assertThrows(IllegalArgumentException::class.java) {
            PotionRule(PotionTier.BASE, 100, 25, " ")
        }
    }
}
