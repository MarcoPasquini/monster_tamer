package it.uni.monstertamer.economy.domain.policy

import it.uni.monstertamer.economy.domain.model.DailyBonusRule
import it.uni.monstertamer.economy.domain.model.PlayerStreak
import java.time.LocalDate

object DailyBonusPolicy {
    fun streakForClaim(previousStreak: PlayerStreak?, gameDate: LocalDate): Int =
        if (previousStreak != null && previousStreak.lastGameDate == gameDate.minusDays(1)) {
            Math.addExact(previousStreak.currentStreak, 1)
        } else {
            1
        }

    fun rewardForStreak(streakDays: Int, rule: DailyBonusRule): Long {
        require(streakDays > 0) { "A streak must contain at least one day" }
        val streakBonus = Math.multiplyExact(
            streakDays - 1L,
            rule.consecutiveDayIncrementCoins,
        )
        return Math.addExact(rule.baseRewardCoins, streakBonus)
    }
}
