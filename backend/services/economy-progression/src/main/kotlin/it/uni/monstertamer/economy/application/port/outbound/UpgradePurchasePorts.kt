package it.uni.monstertamer.economy.application.port.outbound

import it.uni.monstertamer.economy.domain.model.LevelUpgradePricingRule
import java.time.Instant
import java.util.UUID

interface LevelUpgradePricing {
    fun rule(): LevelUpgradePricingRule
}

data class CollectionUpgradePrevalidation(
    val eligible: Boolean,
    val currentLevel: Int,
    val rejectionCode: String?,
)

data class CollectionUpgradeResult(
    val collectionOperationId: UUID,
    val newLevel: Int,
)

interface CollectionUpgradeGateway {
    fun prevalidateUpgrade(
        playerId: UUID,
        ownedMonsterId: UUID,
    ): CollectionUpgradePrevalidation

    fun applyUpgrade(
        playerId: UUID,
        ownedMonsterId: UUID,
        expectedLevel: Int,
        idempotencyKey: String,
    ): CollectionUpgradeResult
}

data class UpgradePricingState(
    val successfulUpgrades: Int,
    val purchaseInProgress: Boolean,
)

data class UpgradePurchaseOperation(
    val id: UUID,
    val playerId: UUID,
    val ownedMonsterId: UUID,
    val successfulUpgradesBeforePurchase: Int,
    val priceCoins: Long,
    val pricingRuleVersion: String,
    val idempotencyKey: String,
    val requestFingerprint: String,
    val status: PurchaseOperationStatus,
    val failureCode: String?,
    val responseBalanceCoins: Long?,
    val collectionOperationId: UUID?,
    val expectedLevel: Int?,
    val newLevel: Int?,
)

interface UpgradePurchaseRepository {
    fun pricingState(playerId: UUID, ownedMonsterId: UUID): UpgradePricingState

    fun begin(
        operationId: UUID,
        playerId: UUID,
        ownedMonsterId: UUID,
        expectedSuccessfulUpgrades: Int,
        rule: LevelUpgradePricingRule,
        idempotencyKey: String,
        requestFingerprint: String,
        now: Instant,
    ): UpgradePurchaseOperation

    fun storeExpectedLevel(operationId: UUID, expectedLevel: Int, now: Instant): UpgradePurchaseOperation

    fun hasSufficientFunds(operationId: UUID): Boolean

    fun debit(operationId: UUID, now: Instant): UpgradePurchaseOperation

    fun failBeforeDebit(operationId: UUID, failureCode: String, now: Instant): UpgradePurchaseOperation

    fun requireCompensation(operationId: UUID, failureCode: String, now: Instant): UpgradePurchaseOperation

    fun compensate(operationId: UUID, now: Instant): UpgradePurchaseOperation

    fun complete(
        operationId: UUID,
        result: CollectionUpgradeResult,
        now: Instant,
    ): UpgradePurchaseOperation
}
