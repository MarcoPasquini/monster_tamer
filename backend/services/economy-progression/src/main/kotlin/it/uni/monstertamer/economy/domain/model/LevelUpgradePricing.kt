package it.uni.monstertamer.economy.domain.model

data class LevelUpgradePricingRule(
    val basePriceCoins: Long,
    val incrementCoins: Long,
    val version: String,
) {
    init {
        require(basePriceCoins > 0) { "Base upgrade price must be positive" }
        require(incrementCoins >= 0) { "Upgrade price increment must not be negative" }
        require(version.isNotBlank()) { "Upgrade pricing rule version must not be blank" }
    }

    fun priceAfter(successfulUpgrades: Int): Long {
        require(successfulUpgrades >= 0) { "Successful upgrade count must not be negative" }
        return Math.addExact(basePriceCoins, Math.multiplyExact(incrementCoins, successfulUpgrades.toLong()))
    }
}
