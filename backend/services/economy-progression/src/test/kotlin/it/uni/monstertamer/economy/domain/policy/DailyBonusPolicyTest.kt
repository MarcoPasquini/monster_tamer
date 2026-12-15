package it.uni.monstertamer.economy.domain.policy

import it.uni.monstertamer.economy.domain.model.DailyBonusRule
import it.uni.monstertamer.economy.domain.model.PlayerStreak
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertThrows
import org.junit.jupiter.api.Test
import java.time.LocalDate

class DailyBonusPolicyTest {
    private val defaultRule = DailyBonusRule(
        baseRewardCoins = 100L,
        consecutiveDayIncrementCoins = 25L,
    )

    @Test
    fun `daily reward starts at configured base and increases by configured increment for each consecutive day`() {
        assertEquals(100L, DailyBonusPolicy.rewardForStreak(1, defaultRule))
        assertEquals(125L, DailyBonusPolicy.rewardForStreak(2, defaultRule))
        assertEquals(150L, DailyBonusPolicy.rewardForStreak(3, defaultRule))

        val customRule = DailyBonusRule(baseRewardCoins = 250L, consecutiveDayIncrementCoins = 0L)
        assertEquals(250L, DailyBonusPolicy.rewardForStreak(1, customRule))
        assertEquals(250L, DailyBonusPolicy.rewardForStreak(5, customRule))
    }

    @Test
    fun `daily bonus rule rejects non-positive base reward or negative increment`() {
        assertThrows(IllegalArgumentException::class.java) {
            DailyBonusRule(baseRewardCoins = 0L, consecutiveDayIncrementCoins = 25L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            DailyBonusRule(baseRewardCoins = -10L, consecutiveDayIncrementCoins = 25L)
        }
        assertThrows(IllegalArgumentException::class.java) {
            DailyBonusRule(baseRewardCoins = 100L, consecutiveDayIncrementCoins = -1L)
        }
    }

    @Test
    fun `streak continues only when the previous claim was on the preceding game date`() {
        val gameDate = LocalDate.parse("2026-12-06")

        assertEquals(
            4,
            DailyBonusPolicy.streakForClaim(
                PlayerStreak(currentStreak = 3, lastGameDate = gameDate.minusDays(1)),
                gameDate,
            ),
        )
        assertEquals(
            1,
            DailyBonusPolicy.streakForClaim(
                PlayerStreak(currentStreak = 3, lastGameDate = gameDate.minusDays(2)),
                gameDate,
            ),
        )
        assertEquals(1, DailyBonusPolicy.streakForClaim(null, gameDate))
    }
}
