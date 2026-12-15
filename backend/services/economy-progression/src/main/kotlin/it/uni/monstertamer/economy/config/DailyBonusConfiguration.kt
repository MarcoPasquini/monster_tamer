package it.uni.monstertamer.economy.config

import io.quarkus.runtime.Startup
import io.smallrye.config.ConfigMapping
import it.uni.monstertamer.economy.application.port.outbound.DailyBonusRules
import it.uni.monstertamer.economy.domain.model.DailyBonusRule
import jakarta.enterprise.context.ApplicationScoped

@ConfigMapping(prefix = "economy.daily-bonus")
interface DailyBonusConfiguration {
    fun baseRewardCoins(): Long

    fun consecutiveDayIncrementCoins(): Long
}

@ApplicationScoped
@Startup
class ConfiguredDailyBonusRules(
    configuration: DailyBonusConfiguration,
) : DailyBonusRules {
    private val rule = DailyBonusRule(
        baseRewardCoins = configuration.baseRewardCoins(),
        consecutiveDayIncrementCoins = configuration.consecutiveDayIncrementCoins(),
    )

    override fun rule(): DailyBonusRule = rule
}
