package it.uni.monstertamer.economy.domain.model

import java.time.LocalDate

data class PlayerStreak(
    val currentStreak: Int,
    val lastGameDate: LocalDate,
) {
    init {
        require(currentStreak > 0)
    }
}
