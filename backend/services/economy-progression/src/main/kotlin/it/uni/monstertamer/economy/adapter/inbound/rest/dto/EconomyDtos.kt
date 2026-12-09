package it.uni.monstertamer.economy.adapter.inbound.rest.dto

import it.uni.monstertamer.economy.domain.model.PotionTier
import java.time.LocalDate
import java.util.UUID

data class WalletResponse(
    val balanceCoins: Long,
)

data class DailyBonusStatusResponse(
    val gameDate: LocalDate,
    val walletBalanceCoins: Long,
    val claimedToday: Boolean,
    val streakDaysIfClaimedToday: Int,
    val todayRewardCoins: Long,
    val nextGameDate: LocalDate,
    val nextDayRewardCoins: Long,
    val claimedDatesThisMonth: List<LocalDate>,
)

data class ClaimDailyBonusResponse(
    val gameDate: LocalDate,
    val streakDays: Int,
    val coinsGranted: Long,
    val walletBalanceCoins: Long,
    val nextGameDate: LocalDate,
    val nextDayRewardCoins: Long,
)

data class HealPurchaseRequest(
    val ownedMonsterId: String? = null,
    val potionTier: String? = null,
)

data class PotionOptionResponse(
    val tier: PotionTier,
    val priceCoins: Long,
    val healAmountHp: Int,
)

data class HealPurchaseResponse(
    val operationId: UUID,
    val ownedMonsterId: UUID,
    val potionTier: PotionTier,
    val coinsSpent: Long,
    val healedAmountHp: Int,
    val currentHp: Int,
    val maxHp: Int,
    val walletBalanceCoins: Long,
)
