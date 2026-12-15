package it.uni.monstertamer.economy.domain.model

import java.time.LocalDate
import java.util.UUID

data class DailyBonusRule(
    val baseRewardCoins: Long,
    val consecutiveDayIncrementCoins: Long,
) {
    init {
        require(baseRewardCoins > 0) { "Base daily bonus reward must be positive" }
        require(consecutiveDayIncrementCoins >= 0) { "Daily bonus consecutive-day increment must not be negative" }
    }
}

data class DailyBonusClaim(
    val id: UUID,
    val gameDate: LocalDate,
    val streakDays: Int,
    val amountCoins: Long,
) {
    init {
        require(streakDays > 0)
        require(amountCoins > 0)
    }
}
