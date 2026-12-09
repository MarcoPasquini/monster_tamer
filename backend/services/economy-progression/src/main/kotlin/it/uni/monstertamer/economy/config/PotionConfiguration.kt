package it.uni.monstertamer.economy.config

import it.uni.monstertamer.economy.application.port.outbound.PotionCatalog
import it.uni.monstertamer.economy.domain.model.PotionCatalog as DomainPotionCatalog
import it.uni.monstertamer.economy.domain.model.PotionRule
import it.uni.monstertamer.economy.domain.model.PotionTier
import io.smallrye.config.ConfigMapping
import jakarta.enterprise.context.ApplicationScoped

@ConfigMapping(prefix = "economy.healing")
interface HealingPotionConfiguration {
    fun rulesVersion(): String

    fun base(): PotionValues

    fun pro(): PotionValues

    fun ultra(): PotionValues
}

interface PotionValues {
    fun priceCoins(): Long

    fun healAmountHp(): Int
}

@ApplicationScoped
class ConfiguredPotionCatalog(
    configuration: HealingPotionConfiguration,
) : PotionCatalog {
    private val catalog = DomainPotionCatalog(
        listOf(
            configuration.base().toRule(PotionTier.BASE, configuration.rulesVersion()),
            configuration.pro().toRule(PotionTier.PRO, configuration.rulesVersion()),
            configuration.ultra().toRule(PotionTier.ULTRA, configuration.rulesVersion()),
        ),
    )

    override fun ruleFor(tier: PotionTier): PotionRule = catalog.ruleFor(tier)

    override fun allRules(): List<PotionRule> = catalog.allRules()

    private fun PotionValues.toRule(tier: PotionTier, version: String): PotionRule = PotionRule(
        tier = tier,
        priceCoins = priceCoins(),
        healAmountHp = healAmountHp(),
        version = version,
    )
}
