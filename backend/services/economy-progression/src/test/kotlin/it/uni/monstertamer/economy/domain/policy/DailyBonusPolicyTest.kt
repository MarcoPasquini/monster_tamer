package it.uni.monstertamer.economy.domain.policy

import it.uni.monstertamer.economy.domain.model.PlayerStreak
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.time.LocalDate

class DailyBonusPolicyTest {
    @Test
    fun `daily reward starts at 100 and increases by 25 for each consecutive day`() {
        assertEquals(100L, DailyBonusPolicy.rewardForStreak(1))
        assertEquals(125L, DailyBonusPolicy.rewardForStreak(2))
        assertEquals(150L, DailyBonusPolicy.rewardForStreak(3))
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
