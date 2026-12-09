package it.uni.monstertamer.economy.application.usecase

import it.uni.monstertamer.economy.application.exception.CollectionPurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.CollectionUnavailableException
import it.uni.monstertamer.economy.application.exception.HealPurchaseRejectedException
import it.uni.monstertamer.economy.application.exception.HealPurchaseRetryableException
import it.uni.monstertamer.economy.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.economy.application.exception.InvalidHealRequestException
import it.uni.monstertamer.economy.application.exception.InvalidIdempotencyKeyException
import it.uni.monstertamer.economy.application.exception.InvalidPotionTierException
import it.uni.monstertamer.economy.application.port.outbound.CollectionPurchaseGateway
import it.uni.monstertamer.economy.application.port.outbound.PotionCatalog
import it.uni.monstertamer.economy.application.port.outbound.PurchaseOperation
import it.uni.monstertamer.economy.application.port.outbound.PurchaseOperationStatus
import it.uni.monstertamer.economy.application.result.HealPurchaseResult
import it.uni.monstertamer.economy.application.port.outbound.GameTimeProvider
import it.uni.monstertamer.economy.domain.model.PotionTier
import jakarta.enterprise.context.ApplicationScoped
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID

@ApplicationScoped
class HealOwnedMonsterUseCase(
    private val potionCatalog: PotionCatalog,
    private val collectionGateway: CollectionPurchaseGateway,
    private val transactions: HealPurchaseTransactions,
    private val gameTimeProvider: GameTimeProvider,
) {
    fun execute(
        playerId: UUID,
        ownedMonsterId: String?,
        rawPotionTier: String?,
        idempotencyKey: String?,
    ): HealPurchaseResult {
        val monsterText = ownedMonsterId?.trim()?.takeIf(CANONICAL_UUID_PATTERN::matches)
            ?: throw InvalidHealRequestException("ownedMonsterId")
        val monsterId = try {
            UUID.fromString(monsterText)
        } catch (_: IllegalArgumentException) {
            throw InvalidHealRequestException("ownedMonsterId")
        }
        val tier = rawPotionTier?.trim()?.uppercase(Locale.ROOT)
            ?.let { raw -> PotionTier.entries.firstOrNull { it.name == raw } }
            ?: throw InvalidPotionTierException()
        val key = idempotencyKey?.trim()?.takeIf(IDEMPOTENCY_KEY_PATTERN::matches)
            ?: throw InvalidIdempotencyKeyException()
        val fingerprint = fingerprint(monsterId, tier)
        val now = gameTimeProvider.now()
        val operation = transactions.begin(
            operationId = UUID.randomUUID(),
            playerId = playerId,
            ownedMonsterId = monsterId,
            rule = potionCatalog.ruleFor(tier),
            idempotencyKey = key,
            requestFingerprint = fingerprint,
            now = now,
        )
        if (operation.requestFingerprint != fingerprint) {
            throw IdempotencyKeyReusedException()
        }
        return advance(operation)
    }

    private fun advance(initial: PurchaseOperation): HealPurchaseResult {
        var operation = initial
        when (operation.status) {
            PurchaseOperationStatus.COMPLETED -> return operation.toResult()
            PurchaseOperationStatus.FAILED -> throw HealPurchaseRejectedException(
                operation.failureCode ?: "PURCHASE_FAILED",
            )
            PurchaseOperationStatus.COMPENSATED -> throw HealPurchaseRejectedException(
                operation.failureCode ?: "PURCHASE_REJECTED",
            )
            PurchaseOperationStatus.COMPENSATION_REQUIRED -> {
                operation = transactions.compensate(operation.id, gameTimeProvider.now())
                throw HealPurchaseRejectedException(operation.failureCode ?: "PURCHASE_REJECTED")
            }
            PurchaseOperationStatus.PENDING -> operation = prevalidateThenDebit(operation)
            PurchaseOperationStatus.DEBITED -> Unit
        }

        return when (operation.status) {
            PurchaseOperationStatus.COMPLETED -> operation.toResult()
            PurchaseOperationStatus.FAILED,
            PurchaseOperationStatus.COMPENSATED,
            -> throw HealPurchaseRejectedException(operation.failureCode ?: "PURCHASE_REJECTED")
            PurchaseOperationStatus.COMPENSATION_REQUIRED -> {
                operation = transactions.compensate(operation.id, gameTimeProvider.now())
                throw HealPurchaseRejectedException(operation.failureCode ?: "PURCHASE_REJECTED")
            }
            PurchaseOperationStatus.PENDING -> throw HealPurchaseRetryableException()
            PurchaseOperationStatus.DEBITED -> applyAndComplete(operation)
        }
    }

    private fun prevalidateThenDebit(operation: PurchaseOperation): PurchaseOperation {
        if (!transactions.hasSufficientFunds(operation.id)) {
            val failed = transactions.failBeforeDebit(
                operationId = operation.id,
                failureCode = INSUFFICIENT_FUNDS_CODE,
                now = gameTimeProvider.now(),
            )
            if (failed.status != PurchaseOperationStatus.DEBITED) {
                throw HealPurchaseRejectedException(INSUFFICIENT_FUNDS_CODE)
            }
            return failed
        }

        try {
            val prevalidation = collectionGateway.prevalidateHeal(
                playerId = operation.playerId,
                ownedMonsterId = operation.ownedMonsterId,
                healAmountHp = operation.healAmountHp,
            )
            if (!prevalidation.eligible) {
                throw CollectionPurchaseRejectedException(422, "MONSTER_NOT_ELIGIBLE")
            }
        } catch (exception: CollectionPurchaseRejectedException) {
            if (exception.status == 401 || exception.status == 403 &&
                exception.code !in OWNERSHIP_REJECTION_CODES
            ) {
                throw HealPurchaseRetryableException(exception)
            }
            val failed = transactions.failBeforeDebit(
                operationId = operation.id,
                failureCode = exception.code,
                now = gameTimeProvider.now(),
            )
            if (failed.status != PurchaseOperationStatus.DEBITED) {
                throw HealPurchaseRejectedException(exception.code)
            }
            return failed
        } catch (exception: CollectionUnavailableException) {
            throw HealPurchaseRetryableException(exception)
        }

        return transactions.debit(operation.id, gameTimeProvider.now())
    }

    private fun applyAndComplete(operation: PurchaseOperation): HealPurchaseResult {
        val applied = try {
            collectionGateway.applyHeal(
                playerId = operation.playerId,
                ownedMonsterId = operation.ownedMonsterId,
                healAmountHp = operation.healAmountHp,
                idempotencyKey = operation.id.toString(),
            )
        } catch (exception: CollectionPurchaseRejectedException) {
            if (!isDefinitivePurchaseRejection(exception)) {
                throw HealPurchaseRetryableException(exception)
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
            throw HealPurchaseRejectedException(compensated.failureCode ?: failureCode)
        } catch (exception: CollectionUnavailableException) {
            throw HealPurchaseRetryableException(exception)
        }

        if (applied.healedAmountHp !in 0..operation.healAmountHp ||
            applied.currentHp !in 1..applied.maxHp ||
            applied.maxHp < 1
        ) {
            throw HealPurchaseRetryableException()
        }
        return transactions.complete(operation.id, applied, gameTimeProvider.now()).toResult()
    }

    private fun isDefinitivePurchaseRejection(exception: CollectionPurchaseRejectedException): Boolean =
        exception.status in setOf(400, 401, 403, 404, 409, 422) ||
            exception.code in OWNERSHIP_REJECTION_CODES

    private fun fingerprint(ownedMonsterId: UUID, tier: PotionTier): String {
        val bytes = "$ownedMonsterId:$tier".toByteArray(Charsets.UTF_8)
        return MessageDigest.getInstance("SHA-256")
            .digest(bytes)
            .joinToString("") { it.toUByte().toString(16).padStart(2, '0') }
    }

    private fun PurchaseOperation.toResult(): HealPurchaseResult = HealPurchaseResult(
        operationId = id,
        ownedMonsterId = ownedMonsterId,
        potionTier = potionTier,
        coinsSpent = priceCoins,
        healedAmountHp = healedAmountHp
            ?: throw HealPurchaseRetryableException(),
        currentHp = currentHp
            ?: throw HealPurchaseRetryableException(),
        maxHp = maxHp
            ?: throw HealPurchaseRetryableException(),
        walletBalanceCoins = responseBalanceCoins
            ?: throw HealPurchaseRetryableException(),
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
