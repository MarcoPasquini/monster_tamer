package it.uni.monstertamer.economy.config

import it.uni.monstertamer.economy.application.port.outbound.LevelUpgradePricing
import it.uni.monstertamer.economy.domain.model.LevelUpgradePricingRule
import io.smallrye.config.ConfigMapping
import jakarta.enterprise.context.ApplicationScoped

@ConfigMapping(prefix = "economy.upgrade")
interface LevelUpgradePricingConfiguration {
    fun rulesVersion(): String

    fun basePriceCoins(): Long

    fun priceIncrementCoins(): Long
}

@ApplicationScoped
class ConfiguredLevelUpgradePricing(
    configuration: LevelUpgradePricingConfiguration,
) : LevelUpgradePricing {
    private val rule = LevelUpgradePricingRule(
        basePriceCoins = configuration.basePriceCoins(),
        incrementCoins = configuration.priceIncrementCoins(),
        version = configuration.rulesVersion(),
    )

    override fun rule(): LevelUpgradePricingRule = rule
}
