package it.uni.monstertamer.economy.application.result

import java.time.LocalDate
import java.util.UUID

data class WalletResult(
    val balanceCoins: Long,
)

data class WalletInitializationResult(
    val operationId: UUID,
    val playerId: UUID,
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
    val alreadyClaimed: Boolean,
)
