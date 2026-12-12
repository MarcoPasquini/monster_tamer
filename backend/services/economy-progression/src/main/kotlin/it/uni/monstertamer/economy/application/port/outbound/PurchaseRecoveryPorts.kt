package it.uni.monstertamer.economy.application.port.outbound

import java.time.Instant
import java.util.UUID

enum class RecoverablePurchaseType {
    HEAL,
    UPGRADE,
}

data class RecoverablePurchase(
    val id: UUID,
    val playerId: UUID,
    val ownedMonsterId: UUID,
    val type: RecoverablePurchaseType,
    val idempotencyKey: String,
    val potionTier: PotionTierSnapshot?,
    val expectedSuccessfulUpgradeCount: Int?,
    val recoveryAttempts: Int,
) {
    enum class PotionTierSnapshot {
        BASE,
        PRO,
        ULTRA,
    }
}

data class PurchaseRecoveryRetry(
    val operationId: UUID,
    val type: RecoverablePurchaseType,
    val attemptCount: Int,
    val recordedAt: Instant,
    val nextAttemptAt: Instant?,
    val lastError: String,
)

interface PurchaseRecoveryRepository {
    fun claimNext(
        type: RecoverablePurchaseType,
        now: Instant,
        leaseUntil: Instant,
    ): RecoverablePurchase?

    fun scheduleRetry(retry: PurchaseRecoveryRetry)

    fun clearRecovery(operationId: UUID, type: RecoverablePurchaseType)
}
