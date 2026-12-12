package it.uni.monstertamer.economy.application.usecase

import it.uni.monstertamer.economy.application.exception.CollectionPurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.CollectionUnavailableException
import it.uni.monstertamer.economy.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.economy.application.exception.InvalidUpgradeRequestException
import it.uni.monstertamer.economy.application.exception.UpgradePurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.UpgradePurchaseRetryableException
import it.uni.monstertamer.economy.application.port.outbound.CollectionUpgradeGateway
import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import it.uni.monstertamer.economy.application.port.outbound.LevelUpgradePricing
import it.uni.monstertamer.economy.application.port.outbound.PurchaseOperationStatus
import it.uni.monstertamer.economy.application.port.outbound.UpgradePurchaseOperation
import it.uni.monstertamer.economy.application.result.LevelUpgradePurchaseResult
import jakarta.enterprise.context.ApplicationScoped
import java.util.UUID

@ApplicationScoped
class PurchaseLevelUpgradeUseCase(
    private val pricing: LevelUpgradePricing,
    private val collectionGateway: CollectionUpgradeGateway,
    private val transactions: UpgradePurchaseTransactions,
    private val gameTimeProvider: GameTimeProvider,
) {
    fun execute(
        playerId: UUID,
        rawOwnedMonsterId: String?,
        expectedSuccessfulUpgradeCount: Int?,
        idempotencyKey: String?,
    ): LevelUpgradePurchaseResult {
        val ownedMonsterId = PurchaseRequestSupport.parseCanonicalUuid(rawOwnedMonsterId) {
            throw InvalidUpgradeRequestException("ownedMonsterId")
        }
        val expectedCount = expectedSuccessfulUpgradeCount
            ?.takeIf { it >= 0 }
            ?: throw InvalidUpgradeRequestException("expectedSuccessfulUpgradeCount")
        val key = PurchaseRequestSupport.parseIdempotencyKey(idempotencyKey)
        val fingerprint = PurchaseRequestSupport.sha256Hex("$ownedMonsterId:$expectedCount")
        val now = gameTimeProvider.now()
        val operation = transactions.begin(
            operationId = UUID.randomUUID(),
            playerId = playerId,
            ownedMonsterId = ownedMonsterId,
            expectedSuccessfulUpgrades = expectedCount,
            rule = pricing.rule(),
            idempotencyKey = key,
            requestFingerprint = fingerprint,
            now = now,
        )
        if (operation.requestFingerprint != fingerprint) {
            throw IdempotencyKeyReusedException()
        }
        return advance(operation)
    }

    private fun advance(initial: UpgradePurchaseOperation): LevelUpgradePurchaseResult {
        var operation = initial
        when (operation.status) {
            PurchaseOperationStatus.COMPLETED -> return operation.toResult()
            PurchaseOperationStatus.FAILED -> throw UpgradePurchaseRejectedException(
                operation.failureCode ?: "PURCHASE_FAILED",
            )
            PurchaseOperationStatus.COMPENSATED -> throw UpgradePurchaseRejectedException(
                operation.failureCode ?: "PURCHASE_REJECTED",
            )
            PurchaseOperationStatus.COMPENSATION_REQUIRED -> {
                operation = transactions.compensate(operation.id, gameTimeProvider.now())
                if (operation.status == PurchaseOperationStatus.COMPLETED) {
                    return operation.toResult()
                }
                throw UpgradePurchaseRejectedException(operation.failureCode ?: "PURCHASE_REJECTED")
            }
            PurchaseOperationStatus.PENDING -> operation = prevalidateThenDebit(operation)
            PurchaseOperationStatus.DEBITED -> Unit
        }

        return when (operation.status) {
            PurchaseOperationStatus.COMPLETED -> operation.toResult()
            PurchaseOperationStatus.FAILED,
            PurchaseOperationStatus.COMPENSATED,
            -> throw UpgradePurchaseRejectedException(operation.failureCode ?: "PURCHASE_REJECTED")
            PurchaseOperationStatus.COMPENSATION_REQUIRED -> {
                operation = transactions.compensate(operation.id, gameTimeProvider.now())
                if (operation.status == PurchaseOperationStatus.COMPLETED) {
                    return operation.toResult()
                }
                throw UpgradePurchaseRejectedException(operation.failureCode ?: "PURCHASE_REJECTED")
            }
            PurchaseOperationStatus.PENDING -> throw UpgradePurchaseRetryableException()
            PurchaseOperationStatus.DEBITED -> applyAndComplete(operation)
        }
    }

    private fun prevalidateThenDebit(operation: UpgradePurchaseOperation): UpgradePurchaseOperation {
        if (!transactions.hasSufficientFunds(operation.id)) {
            return transactions.failBeforeDebit(
                operationId = operation.id,
                failureCode = INSUFFICIENT_FUNDS_CODE,
                now = gameTimeProvider.now(),
            )
        }

        val prevalidation = try {
            collectionGateway.prevalidateUpgrade(operation.playerId, operation.ownedMonsterId)
        } catch (exception: CollectionPurchaseRejectedException) {
            if (PurchaseRequestSupport.isServiceAuthRejection(exception)) {
                throw UpgradePurchaseRetryableException(exception)
            }
            return transactions.failBeforeDebit(
                operationId = operation.id,
                failureCode = exception.code,
                now = gameTimeProvider.now(),
            )
        } catch (exception: CollectionUnavailableException) {
            throw UpgradePurchaseRetryableException(exception)
        }
        if (!prevalidation.eligible) {
            val failureCode = prevalidation.rejectionCode ?: "MONSTER_NOT_ELIGIBLE"
            return transactions.failBeforeDebit(
                operationId = operation.id,
                failureCode = failureCode,
                now = gameTimeProvider.now(),
            )
        }
        if (prevalidation.currentLevel < 1) {
            throw UpgradePurchaseRetryableException()
        }
        return transactions.debit(
            operationId = operation.id,
            expectedLevel = prevalidation.currentLevel,
            now = gameTimeProvider.now(),
        )
    }

    private fun applyAndComplete(operation: UpgradePurchaseOperation): LevelUpgradePurchaseResult {
        val expectedLevel = operation.expectedLevel ?: throw UpgradePurchaseRetryableException()
        val applied = try {
            collectionGateway.applyUpgrade(
                playerId = operation.playerId,
                ownedMonsterId = operation.ownedMonsterId,
                expectedLevel = expectedLevel,
                idempotencyKey = operation.id.toString(),
            )
        } catch (exception: CollectionPurchaseRejectedException) {
            if (!PurchaseRequestSupport.isDefinitivePurchaseRejection(exception)) {
                throw UpgradePurchaseRetryableException(exception)
            }
            val compensation = transactions.requireCompensation(
                operationId = operation.id,
                failureCode = exception.code,
                now = gameTimeProvider.now(),
            )
            if (compensation.status == PurchaseOperationStatus.COMPLETED) {
                return compensation.toResult()
            }
            val compensated = transactions.compensate(compensation.id, gameTimeProvider.now())
            if (compensated.status == PurchaseOperationStatus.COMPLETED) {
                return compensated.toResult()
            }
            throw UpgradePurchaseRejectedException(compensated.failureCode ?: exception.code)
        } catch (exception: CollectionUnavailableException) {
            throw UpgradePurchaseRetryableException(exception)
        }
        if (applied.newLevel != Math.addExact(expectedLevel, 1)) {
            throw UpgradePurchaseRetryableException()
        }
        return transactions.complete(operation.id, applied, gameTimeProvider.now()).toResult()
    }

    private fun UpgradePurchaseOperation.toResult(): LevelUpgradePurchaseResult = LevelUpgradePurchaseResult(
        operationId = id,
        ownedMonsterId = ownedMonsterId,
        coinsSpent = priceCoins,
        newLevel = newLevel ?: throw UpgradePurchaseRetryableException(),
        successfulUpgradeCount = Math.addExact(successfulUpgradesBeforePurchase, 1),
        walletBalanceCoins = responseBalanceCoins ?: throw UpgradePurchaseRetryableException(),
    )

    companion object {
        private const val INSUFFICIENT_FUNDS_CODE = "INSUFFICIENT_FUNDS"
    }
}
