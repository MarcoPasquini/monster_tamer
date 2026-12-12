package it.uni.monstertamer.economy.domain.policy

import it.uni.monstertamer.economy.domain.model.EncounterRewardRule
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class EncounterRewardPolicyTest {
    private val rule = EncounterRewardRule(
        coinsPerOpponentMaxHp = 1,
        thresholdIncrementPercent = 25,
        duplicateBonusPercent = 50,
        version = "test-v1",
    )

    @Test
    fun `reward scales with opponent max HP and threshold without excessive level multiplication`() {
        assertEquals(100, EncounterRewardPolicy.victoryReward(100, 0, false, rule).baseCoins)
        assertEquals(125, EncounterRewardPolicy.victoryReward(100, 1, false, rule).baseCoins)
        assertEquals(150, EncounterRewardPolicy.victoryReward(100, 2, false, rule).baseCoins)
        assertEquals(1_901, EncounterRewardPolicy.victoryReward(1_901, 0, false, rule).baseCoins)
        assertEquals(2_377, EncounterRewardPolicy.victoryReward(1_901, 1, false, rule).baseCoins)
    }

    @Test
    fun `duplicate bonus is fifty percent of the actual base reward rounded up`() {
        val reward = EncounterRewardPolicy.victoryReward(100, 1, true, rule)
        assertEquals(125, reward.baseCoins)
        assertEquals(63, reward.duplicateBonusCoins)
        assertEquals(188, reward.totalCoins)

        assertEquals(0, EncounterRewardPolicy.victoryReward(100, 1, false, rule).duplicateBonusCoins)
    }

    @Test
    fun `fractional HP rewards round up without losing the progression`() {
        assertEquals(95, EncounterRewardPolicy.victoryReward(95, 0, false, rule).baseCoins)
        assertEquals(119, EncounterRewardPolicy.victoryReward(95, 1, false, rule).baseCoins)
        assertEquals(143, EncounterRewardPolicy.victoryReward(95, 2, false, rule).baseCoins)
    }
}
