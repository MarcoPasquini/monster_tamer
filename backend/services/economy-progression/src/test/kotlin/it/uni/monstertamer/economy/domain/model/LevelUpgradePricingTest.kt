package it.uni.monstertamer.economy.domain.model

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test

class LevelUpgradePricingTest {
    private val rule = LevelUpgradePricingRule(
        basePriceCoins = 500,
        incrementCoins = 150,
        version = "test-v1",
    )

    @Test
    fun `price increases by configured amount after each successful purchase`() {
        assertEquals(500, rule.priceAfter(0))
        assertEquals(650, rule.priceAfter(1))
        assertEquals(800, rule.priceAfter(2))
    }

    @Test
    fun `pricing rejects negative counts and overflow`() {
        assertThrows(IllegalArgumentException::class.java) { rule.priceAfter(-1) }
        assertThrows(ArithmeticException::class.java) {
            LevelUpgradePricingRule(Long.MAX_VALUE, 1, "test-v1").priceAfter(1)
        }
    }
}
