package it.uni.monstertamer.economy.domain.policy

import it.uni.monstertamer.economy.domain.model.PlayerStreak
import java.time.LocalDate

object DailyBonusPolicy {
    const val BASE_REWARD_COINS = 100L
    const val CONSECUTIVE_DAY_INCREMENT_COINS = 25L

    fun streakForClaim(previousStreak: PlayerStreak?, gameDate: LocalDate): Int =
        if (previousStreak?.lastGameDate == gameDate.minusDays(1)) {
            Math.addExact(previousStreak.currentStreak, 1)
        } else {
            1
        }

    fun rewardForStreak(streakDays: Int): Long {
        require(streakDays > 0) { "A streak must contain at least one day" }
        val streakBonus = Math.multiplyExact(
            streakDays - 1L,
            CONSECUTIVE_DAY_INCREMENT_COINS,
        )
        return Math.addExact(BASE_REWARD_COINS, streakBonus)
    }
}
