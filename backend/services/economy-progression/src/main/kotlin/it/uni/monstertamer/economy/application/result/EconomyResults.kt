package it.uni.monstertamer.economy.application.result

import java.time.LocalDate

data class WalletResult(
    val balanceCoins: Long,
)

data class DailyBonusStatusResult(
    val gameDate: LocalDate,
    val walletBalanceCoins: Long,
    val claimedToday: Boolean,
    val streakDaysIfClaimedToday: Int,
    val todayRewardCoins: Long,
    val nextGameDate: LocalDate,
    val nextDayRewardCoins: Long,
    val claimedDatesThisMonth: List<LocalDate>,
)

data class ClaimDailyBonusResult(
    val gameDate: LocalDate,
    val streakDays: Int,
    val coinsGranted: Long,
    val walletBalanceCoins: Long,
    val nextGameDate: LocalDate,
    val nextDayRewardCoins: Long,
)
