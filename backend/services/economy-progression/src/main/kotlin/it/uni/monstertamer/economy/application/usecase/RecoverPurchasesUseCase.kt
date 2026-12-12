package it.uni.monstertamer.economy.application.usecase

import it.uni.monstertamer.economy.application.exception.HealPurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.UpgradePurchaseRejectedException
import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import it.uni.monstertamer.economy.application.port.outbound.PurchaseRecoveryRepository
import it.uni.monstertamer.economy.application.port.outbound.PurchaseRecoveryRetry
import it.uni.monstertamer.economy.application.port.outbound.RecoverablePurchase
import it.uni.monstertamer.economy.application.port.outbound.RecoverablePurchaseType
import jakarta.enterprise.context.ApplicationScoped
import org.jboss.logging.Logger
import java.time.Duration

@ApplicationScoped
class RecoverPurchasesUseCase(
    private val recoveryRepository: PurchaseRecoveryRepository,
    private val healOwnedMonster: HealOwnedMonsterUseCase,
    private val purchaseLevelUpgrade: PurchaseLevelUpgradeUseCase,
    private val gameTimeProvider: GameTimeProvider,
) {
    fun recoverNext(type: RecoverablePurchaseType, lease: Duration, maxAttempts: Int): Boolean {
        require(maxAttempts > 0) { "Recovery maxAttempts must be positive" }
        val now = gameTimeProvider.now()
        val operation = recoveryRepository.claimNext(type, now, now.plus(lease)) ?: return false
        try {
            when (operation.type) {
                RecoverablePurchaseType.HEAL -> healOwnedMonster.execute(
                    playerId = operation.playerId,
                    ownedMonsterId = operation.ownedMonsterId.toString(),
                    rawPotionTier = requireNotNull(operation.potionTier).name,
                    idempotencyKey = operation.idempotencyKey,
                )
                RecoverablePurchaseType.UPGRADE -> purchaseLevelUpgrade.execute(
                    playerId = operation.playerId,
                    rawOwnedMonsterId = operation.ownedMonsterId.toString(),
                    expectedSuccessfulUpgradeCount = requireNotNull(operation.expectedSuccessfulUpgradeCount),
                    idempotencyKey = operation.idempotencyKey,
                )
            }
            recoveryRepository.clearRecovery(operation.id, operation.type)
        } catch (exception: HealPurchaseRejectedException) {
            recoveryRepository.clearRecovery(operation.id, operation.type)
        } catch (exception: UpgradePurchaseRejectedException) {
            recoveryRepository.clearRecovery(operation.id, operation.type)
        } catch (exception: RuntimeException) {
            scheduleRetry(operation, exception, maxAttempts)
        }
        return true
    }

    private fun scheduleRetry(operation: RecoverablePurchase, exception: RuntimeException, maxAttempts: Int) {
        val attempts = operation.recoveryAttempts + 1
        val exhausted = attempts >= maxAttempts
        val backoffSeconds = (1L shl attempts.coerceAtMost(MAX_BACKOFF_SHIFT))
            .coerceAtMost(MAX_BACKOFF_SECONDS) + Math.floorMod(operation.id.hashCode(), 2)
        recoveryRepository.scheduleRetry(
            PurchaseRecoveryRetry(
                operationId = operation.id,
                type = operation.type,
                attemptCount = attempts,
                recordedAt = gameTimeProvider.now(),
                nextAttemptAt = if (exhausted) null else gameTimeProvider.now().plusSeconds(backoffSeconds),
                lastError = exception::class.simpleName ?: "RuntimeException",
            ),
        )
        if (exhausted) {
            LOGGER.errorf(
                exception,
                "Purchase recovery exhausted without assuming remote outcome: operationId=%s type=%s attempts=%d",
                operation.id,
                operation.type,
                attempts,
            )
        } else {
            LOGGER.warnf(
                "Purchase recovery scheduled: operationId=%s type=%s attempts=%d backoffSeconds=%d",
                operation.id,
                operation.type,
                attempts,
                backoffSeconds,
            )
        }
    }

    companion object {
        private const val MAX_BACKOFF_SHIFT = 8
        private const val MAX_BACKOFF_SECONDS = 300L
        private val LOGGER = Logger.getLogger(RecoverPurchasesUseCase::class.java)
    }
}
