package it.uni.monstertamer.economy.application.result

import java.util.UUID

data class LevelUpgradeQuoteResult(
    val ownedMonsterId: UUID,
    val currentLevel: Int,
    val priceCoins: Long,
    val successfulUpgradeCount: Int,
    val pricingRuleVersion: String,
)

data class LevelUpgradePurchaseResult(
    val operationId: UUID,
    val ownedMonsterId: UUID,
    val coinsSpent: Long,
    val newLevel: Int,
    val successfulUpgradeCount: Int,
    val walletBalanceCoins: Long,
)
