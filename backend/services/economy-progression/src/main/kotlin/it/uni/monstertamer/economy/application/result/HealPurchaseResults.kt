package it.uni.monstertamer.economy.application.result

import it.uni.monstertamer.economy.domain.model.PotionRule
import it.uni.monstertamer.economy.domain.model.PotionTier
import java.util.UUID

data class PotionOptionResult(
    val tier: PotionTier,
    val priceCoins: Long,
    val healAmountHp: Int,
)

data class HealPurchaseResult(
    val operationId: UUID,
    val ownedMonsterId: UUID,
    val potionTier: PotionTier,
    val coinsSpent: Long,
    val healedAmountHp: Int,
    val currentHp: Int,
    val maxHp: Int,
    val walletBalanceCoins: Long,
)

fun PotionRule.toResult(): PotionOptionResult = PotionOptionResult(
    tier = tier,
    priceCoins = priceCoins,
    healAmountHp = healAmountHp,
)
