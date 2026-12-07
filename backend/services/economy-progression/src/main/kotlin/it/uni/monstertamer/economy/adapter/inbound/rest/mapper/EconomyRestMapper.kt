package it.uni.monstertamer.economy.adapter.inbound.rest.mapper

import it.uni.monstertamer.economy.adapter.inbound.rest.dto.ClaimDailyBonusResponse
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.DailyBonusStatusResponse
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.WalletResponse
import it.uni.monstertamer.economy.application.result.ClaimDailyBonusResult
import it.uni.monstertamer.economy.application.result.DailyBonusStatusResult
import it.uni.monstertamer.economy.application.result.WalletResult

object EconomyRestMapper {
    fun toResponse(result: WalletResult): WalletResponse = WalletResponse(
        balanceCoins = result.balanceCoins,
    )

    fun toResponse(result: DailyBonusStatusResult): DailyBonusStatusResponse = DailyBonusStatusResponse(
        gameDate = result.gameDate,
        walletBalanceCoins = result.walletBalanceCoins,
        claimedToday = result.claimedToday,
        streakDaysIfClaimedToday = result.streakDaysIfClaimedToday,
        todayRewardCoins = result.todayRewardCoins,
        nextGameDate = result.nextGameDate,
        nextDayRewardCoins = result.nextDayRewardCoins,
        claimedDatesThisMonth = result.claimedDatesThisMonth,
    )

    fun toResponse(result: ClaimDailyBonusResult): ClaimDailyBonusResponse = ClaimDailyBonusResponse(
        gameDate = result.gameDate,
        streakDays = result.streakDays,
        coinsGranted = result.coinsGranted,
        walletBalanceCoins = result.walletBalanceCoins,
        nextGameDate = result.nextGameDate,
        nextDayRewardCoins = result.nextDayRewardCoins,
    )
}
