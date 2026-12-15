package it.uni.monstertamer.economy.application.port.outbound

import it.uni.monstertamer.economy.domain.model.PotionRule
import it.uni.monstertamer.economy.domain.model.PotionTier
import java.time.Instant
import java.util.UUID

interface PotionCatalog {
    fun ruleFor(tier: PotionTier): PotionRule

    fun allRules(): List<PotionRule>
}

data class CollectionHealPrevalidation(
    val eligible: Boolean,
    val currentHp: Int,
    val maxHp: Int,
    val rejectionCode: String? = null,
)

data class CollectionHealResult(
    val collectionOperationId: UUID,
    val healedAmountHp: Int,
    val currentHp: Int,
    val maxHp: Int,
)

interface CollectionPurchaseGateway {
    fun prevalidateHeal(
        playerId: UUID,
        ownedMonsterId: UUID,
        healAmountHp: Int,
    ): CollectionHealPrevalidation

    fun applyHeal(
        playerId: UUID,
        ownedMonsterId: UUID,
        healAmountHp: Int,
        idempotencyKey: String,
    ): CollectionHealResult
}

enum class PurchaseOperationStatus {
    PENDING,
    DEBITED,
    COMPLETED,
    COMPENSATION_REQUIRED,
    COMPENSATED,
    FAILED,
}

data class PurchaseOperation(
    val id: UUID,
    val playerId: UUID,
    val ownedMonsterId: UUID,
    val potionTier: PotionTier,
    val priceCoins: Long,
    val healAmountHp: Int,
    val pricingRuleVersion: String,
    val idempotencyKey: String,
    val requestFingerprint: String,
    val status: PurchaseOperationStatus,
    val failureCode: String?,
    val responseBalanceCoins: Long?,
    val collectionOperationId: UUID?,
    val healedAmountHp: Int?,
    val currentHp: Int?,
    val maxHp: Int?,
)

interface HealPurchaseRepository {
    fun begin(
        operationId: UUID,
        playerId: UUID,
        ownedMonsterId: UUID,
        rule: PotionRule,
        idempotencyKey: String,
        requestFingerprint: String,
        now: Instant,
    ): PurchaseOperation

    fun hasSufficientFunds(operationId: UUID): Boolean

    fun debit(operationId: UUID, now: Instant): PurchaseOperation

    fun failBeforeDebit(operationId: UUID, failureCode: String, now: Instant): PurchaseOperation

    fun requireCompensation(operationId: UUID, failureCode: String, now: Instant): PurchaseOperation

    fun compensate(operationId: UUID, now: Instant): PurchaseOperation

    fun complete(
        operationId: UUID,
        result: CollectionHealResult,
        now: Instant,
    ): PurchaseOperation
}
