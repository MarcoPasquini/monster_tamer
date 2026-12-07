package it.uni.monstertamer.economy.domain.model

import java.time.LocalDate
import java.util.UUID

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
