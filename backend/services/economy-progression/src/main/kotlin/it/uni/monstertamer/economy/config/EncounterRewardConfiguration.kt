package it.uni.monstertamer.economy.config

import io.smallrye.config.ConfigMapping
import it.uni.monstertamer.economy.application.port.outbound.EncounterRewardRules
import it.uni.monstertamer.economy.domain.model.EncounterRewardRule
import jakarta.enterprise.context.ApplicationScoped

@ConfigMapping(prefix = "economy.reward")
interface EncounterRewardConfiguration {
    fun rulesVersion(): String

    fun coinsPerOpponentMaxHp(): Long

    fun thresholdIncrementPercent(): Int

    fun duplicateBonusPercent(): Int
}

@ApplicationScoped
class ConfiguredEncounterRewardRules(
    configuration: EncounterRewardConfiguration,
) : EncounterRewardRules {
    private val rule = EncounterRewardRule(
        coinsPerOpponentMaxHp = configuration.coinsPerOpponentMaxHp(),
        thresholdIncrementPercent = configuration.thresholdIncrementPercent(),
        duplicateBonusPercent = configuration.duplicateBonusPercent(),
        version = configuration.rulesVersion(),
    )

    override fun rule(): EncounterRewardRule = rule
}
