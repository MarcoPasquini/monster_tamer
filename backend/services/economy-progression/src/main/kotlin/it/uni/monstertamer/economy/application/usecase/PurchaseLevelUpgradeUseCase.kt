package it.uni.monstertamer.economy.application.usecase

import it.uni.monstertamer.economy.application.exception.CollectionPurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.CollectionUnavailableException
import it.uni.monstertamer.economy.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.economy.application.exception.InvalidIdempotencyKeyException
import it.uni.monstertamer.economy.application.exception.InvalidUpgradeRequestException
import it.uni.monstertamer.economy.application.exception.UpgradePurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.UpgradePurchaseRetryableException
import it.uni.monstertamer.economy.application.port.outbound.CollectionUpgradeGateway
import it.uni.monstertamer.economy.application.port.outbound.LevelUpgradePricing
import it.uni.monstertamer.economy.application.port.outbound.PurchaseOperationStatus
import it.uni.monstertamer.economy.application.port.outbound.UpgradePurchaseOperation
import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import it.uni.monstertamer.economy.application.result.LevelUpgradePurchaseResult
import jakarta.enterprise.context.ApplicationScoped
import java.security.MessageDigest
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
        val ownedMonsterId = parseMonsterId(rawOwnedMonsterId)
        val expectedCount = expectedSuccessfulUpgradeCount
            ?.takeIf { it >= 0 }
            ?: throw InvalidUpgradeRequestException("expectedSuccessfulUpgradeCount")
        val key = idempotencyKey?.trim()?.takeIf(IDEMPOTENCY_KEY_PATTERN::matches)
            ?: throw InvalidIdempotencyKeyException()
        val fingerprint = fingerprint(ownedMonsterId, expectedCount)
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
                throw UpgradePurchaseRejectedException(operation.failureCode ?: "PURCHASE_REJECTED")
            }
            PurchaseOperationStatus.PENDING -> throw UpgradePurchaseRetryableException()
            PurchaseOperationStatus.DEBITED -> applyAndComplete(operation)
        }
    }

    private fun prevalidateThenDebit(operation: UpgradePurchaseOperation): UpgradePurchaseOperation {
        if (!transactions.hasSufficientFunds(operation.id)) {
            val failed = transactions.failBeforeDebit(
                operationId = operation.id,
                failureCode = INSUFFICIENT_FUNDS_CODE,
                now = gameTimeProvider.now(),
            )
            if (failed.status != PurchaseOperationStatus.DEBITED) {
                throw UpgradePurchaseRejectedException(INSUFFICIENT_FUNDS_CODE)
            }
            return failed
        }

        val prevalidation = try {
            collectionGateway.prevalidateUpgrade(operation.playerId, operation.ownedMonsterId)
        } catch (exception: CollectionPurchaseRejectedException) {
            if (exception.status == 401 || exception.status == 403) {
                throw UpgradePurchaseRetryableException(exception)
            }
            val failed = transactions.failBeforeDebit(
                operationId = operation.id,
                failureCode = exception.code,
                now = gameTimeProvider.now(),
            )
            if (failed.status != PurchaseOperationStatus.DEBITED) {
                throw UpgradePurchaseRejectedException(exception.code)
            }
            return failed
        } catch (exception: CollectionUnavailableException) {
            throw UpgradePurchaseRetryableException(exception)
        }
        if (!prevalidation.eligible) {
            val failureCode = prevalidation.rejectionCode ?: "MONSTER_NOT_ELIGIBLE"
            val failed = transactions.failBeforeDebit(
                operationId = operation.id,
                failureCode = failureCode,
                now = gameTimeProvider.now(),
            )
            if (failed.status != PurchaseOperationStatus.DEBITED) {
                throw UpgradePurchaseRejectedException(failureCode)
            }
            return failed
        }
        if (prevalidation.currentLevel < 1) {
            throw UpgradePurchaseRetryableException()
        }
        val preparedOperation = transactions.storeExpectedLevel(
            operationId = operation.id,
            expectedLevel = prevalidation.currentLevel,
            now = gameTimeProvider.now(),
        )
        return transactions.debit(preparedOperation.id, gameTimeProvider.now())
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
            if (!isDefinitivePurchaseRejection(exception)) {
                throw UpgradePurchaseRetryableException(exception)
            }
            val failureCode = if ((exception.status == 401 || exception.status == 403) &&
                exception.code !in OWNERSHIP_REJECTION_CODES
            ) {
                "COLLECTION_SERVICE_UNAVAILABLE"
            } else {
                exception.code
            }
            val compensation = transactions.requireCompensation(
                operationId = operation.id,
                failureCode = failureCode,
                now = gameTimeProvider.now(),
            )
            val compensated = transactions.compensate(compensation.id, gameTimeProvider.now())
            throw UpgradePurchaseRejectedException(compensated.failureCode ?: failureCode)
        } catch (exception: CollectionUnavailableException) {
            throw UpgradePurchaseRetryableException(exception)
        }
        if (applied.newLevel != Math.addExact(expectedLevel, 1)) {
            throw UpgradePurchaseRetryableException()
        }
        return transactions.complete(operation.id, applied, gameTimeProvider.now()).toResult()
    }

    private fun isDefinitivePurchaseRejection(exception: CollectionPurchaseRejectedException): Boolean =
        exception.status in setOf(400, 401, 403, 404, 409, 422) ||
            exception.code in OWNERSHIP_REJECTION_CODES

    private fun parseMonsterId(value: String?): UUID {
        val canonicalUuid = value?.trim()?.takeIf(CANONICAL_UUID_PATTERN::matches)
            ?: throw InvalidUpgradeRequestException("ownedMonsterId")
        return try {
            UUID.fromString(canonicalUuid)
        } catch (_: IllegalArgumentException) {
            throw InvalidUpgradeRequestException("ownedMonsterId")
        }
    }

    private fun fingerprint(ownedMonsterId: UUID, expectedCount: Int): String {
        val bytes = "$ownedMonsterId:$expectedCount".toByteArray(Charsets.UTF_8)
        return MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { it.toUByte().toString(16).padStart(2, '0') }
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
        private val IDEMPOTENCY_KEY_PATTERN = Regex("[A-Za-z0-9._~-]{1,128}")
        private val CANONICAL_UUID_PATTERN = Regex(
            "[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}",
        )
        private val OWNERSHIP_REJECTION_CODES = setOf("OWNERSHIP_VIOLATION", "MONSTER_NOT_FOUND")
    }
}
