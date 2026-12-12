package it.uni.monstertamer.economy.domain.policy

import it.uni.monstertamer.economy.domain.model.EncounterReward
import it.uni.monstertamer.economy.domain.model.EncounterRewardRule

object EncounterRewardPolicy {
    fun victoryReward(
        opponentMaxHp: Int,
        threshold: Int,
        duplicateBonusEligible: Boolean,
        rule: EncounterRewardRule,
    ): EncounterReward {
        require(opponentMaxHp > 0) { "Opponent max HP must be positive" }
        require(threshold >= 0) { "Opponent threshold must not be negative" }
        val base = percentageOf(
            amount = Math.multiplyExact(rule.coinsPerOpponentMaxHp, opponentMaxHp.toLong()),
            percent = Math.addExact(100, Math.multiplyExact(rule.thresholdIncrementPercent, threshold)),
        )
        val duplicate = if (duplicateBonusEligible) percentageOf(base, rule.duplicateBonusPercent) else 0L
        return EncounterReward(base, duplicate)
    }

    private fun percentageOf(amount: Long, percent: Int): Long {
        val numerator = Math.multiplyExact(amount, percent.toLong())
        return Math.addExact(numerator, 99L) / 100L
    }
}
