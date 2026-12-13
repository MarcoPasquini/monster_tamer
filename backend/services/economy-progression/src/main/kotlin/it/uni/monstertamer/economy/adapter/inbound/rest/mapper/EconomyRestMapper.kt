package it.uni.monstertamer.economy.adapter.inbound.rest.mapper

import it.uni.monstertamer.economy.adapter.inbound.rest.dto.ClaimDailyBonusResponse
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.DailyBonusStatusResponse
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.HealPurchaseResponse
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.InitializeWalletResponse
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.LevelUpgradePurchaseResponse
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.LevelUpgradeQuoteResponse
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.PotionOptionResponse
import it.uni.monstertamer.economy.adapter.inbound.rest.dto.WalletResponse
import it.uni.monstertamer.economy.application.result.ClaimDailyBonusResult
import it.uni.monstertamer.economy.application.result.DailyBonusStatusResult
import it.uni.monstertamer.economy.application.result.HealPurchaseResult
import it.uni.monstertamer.economy.application.result.LevelUpgradePurchaseResult
import it.uni.monstertamer.economy.application.result.LevelUpgradeQuoteResult
import it.uni.monstertamer.economy.application.result.PotionOptionResult
import it.uni.monstertamer.economy.application.result.WalletInitializationResult
import it.uni.monstertamer.economy.application.result.WalletResult

object EconomyRestMapper {
    fun toResponse(result: WalletResult): WalletResponse = WalletResponse(
        balanceCoins = result.balanceCoins,
    )

    fun toResponse(result: WalletInitializationResult): InitializeWalletResponse = InitializeWalletResponse(
        operationId = result.operationId,
        playerId = result.playerId,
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

    fun toResponse(result: List<PotionOptionResult>): List<PotionOptionResponse> = result.map { option ->
        PotionOptionResponse(
            tier = option.tier.name,
            priceCoins = option.priceCoins,
            healAmountHp = option.healAmountHp,
        )
    }

    fun toResponse(result: HealPurchaseResult): HealPurchaseResponse = HealPurchaseResponse(
        operationId = result.operationId,
        ownedMonsterId = result.ownedMonsterId,
        potionTier = result.potionTier.name,
        coinsSpent = result.coinsSpent,
        healedAmountHp = result.healedAmountHp,
        currentHp = result.currentHp,
        maxHp = result.maxHp,
        walletBalanceCoins = result.walletBalanceCoins,
    )

    fun toResponse(result: LevelUpgradeQuoteResult): LevelUpgradeQuoteResponse = LevelUpgradeQuoteResponse(
        ownedMonsterId = result.ownedMonsterId,
        currentLevel = result.currentLevel,
        priceCoins = result.priceCoins,
        successfulUpgradeCount = result.successfulUpgradeCount,
        pricingRuleVersion = result.pricingRuleVersion,
    )

    fun toResponse(result: LevelUpgradePurchaseResult): LevelUpgradePurchaseResponse = LevelUpgradePurchaseResponse(
        operationId = result.operationId,
        ownedMonsterId = result.ownedMonsterId,
        coinsSpent = result.coinsSpent,
        newLevel = result.newLevel,
        successfulUpgradeCount = result.successfulUpgradeCount,
        walletBalanceCoins = result.walletBalanceCoins,
    )
}
