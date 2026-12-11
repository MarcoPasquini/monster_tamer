package it.uni.monstertamer.economy.adapter.outbound.persistence.repository

import it.uni.monstertamer.economy.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.economy.application.exception.UpgradePurchaseInProgressException
import it.uni.monstertamer.economy.application.exception.UpgradeQuoteConflictException
import it.uni.monstertamer.economy.application.port.outbound.CollectionUpgradeResult
import it.uni.monstertamer.economy.application.port.outbound.PurchaseOperationStatus
import it.uni.monstertamer.economy.application.port.outbound.UpgradePricingState
import it.uni.monstertamer.economy.application.port.outbound.UpgradePurchaseOperation
import it.uni.monstertamer.economy.application.port.outbound.UpgradePurchaseRepository
import it.uni.monstertamer.economy.domain.model.LevelUpgradePricingRule
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

@ApplicationScoped
class JpaUpgradePurchaseRepository(
    private val entityManager: EntityManager,
) : UpgradePurchaseRepository {
    override fun pricingState(playerId: UUID, ownedMonsterId: UUID): UpgradePricingState {
        val successfulUpgrades = entityManager.createNativeQuery(
            """
                SELECT successful_upgrades
                FROM economy_progression.monster_upgrade_pricing
                WHERE player_id = :playerId AND owned_monster_id = :ownedMonsterId
            """.trimIndent(),
        )
            .setParameter("playerId", playerId)
            .setParameter("ownedMonsterId", ownedMonsterId)
            .resultList
            .firstOrNull()
            ?.let(::asInt)
            ?: 0
        return UpgradePricingState(
            successfulUpgrades = successfulUpgrades,
            purchaseInProgress = hasActivePurchase(playerId, ownedMonsterId),
        )
    }

    override fun begin(
        operationId: UUID,
        playerId: UUID,
        ownedMonsterId: UUID,
        expectedSuccessfulUpgrades: Int,
        rule: LevelUpgradePricingRule,
        idempotencyKey: String,
        requestFingerprint: String,
        now: Instant,
    ): UpgradePurchaseOperation {
        createAndLockWallet(playerId, now)
        findByIdempotencyKey(playerId, idempotencyKey)?.let { existing ->
            if (existing.requestFingerprint != requestFingerprint) {
                throw IdempotencyKeyReusedException()
            }
            return existing
        }

        val successfulUpgrades = lockPricingRow(playerId, ownedMonsterId, now)
        if (successfulUpgrades != expectedSuccessfulUpgrades) {
            throw UpgradeQuoteConflictException("UPGRADE_QUOTE_EXPIRED")
        }
        if (hasActivePurchase(playerId, ownedMonsterId)) {
            throw UpgradePurchaseInProgressException()
        }
        val priceCoins = rule.priceAfter(successfulUpgrades)
        entityManager.createNativeQuery(
            """
                INSERT INTO economy_progression.upgrade_purchase_operations
                    (id, player_id, owned_monster_id, successful_upgrades_before_purchase,
                     price_coins, pricing_rule_version, idempotency_key, request_fingerprint,
                     status, created_at, updated_at)
                VALUES (:id, :playerId, :ownedMonsterId, :successfulUpgrades,
                        :priceCoins, :ruleVersion, :idempotencyKey, :requestFingerprint,
                        :status, :createdAt, :updatedAt)
            """.trimIndent(),
        )
            .setParameter("id", operationId)
            .setParameter("playerId", playerId)
            .setParameter("ownedMonsterId", ownedMonsterId)
            .setParameter("successfulUpgrades", successfulUpgrades)
            .setParameter("priceCoins", priceCoins)
            .setParameter("ruleVersion", rule.version)
            .setParameter("idempotencyKey", idempotencyKey)
            .setParameter("requestFingerprint", requestFingerprint)
            .setParameter("status", PurchaseOperationStatus.PENDING.name)
            .setParameter("createdAt", now.toOffsetDateTime())
            .setParameter("updatedAt", now.toOffsetDateTime())
            .executeUpdate()
        return findOperation(operationId)
    }

    override fun storeExpectedLevel(
        operationId: UUID,
        expectedLevel: Int,
        now: Instant,
    ): UpgradePurchaseOperation {
        val operation = findOperation(operationId)
        if (operation.status == PurchaseOperationStatus.PENDING) {
            entityManager.createNativeQuery(
                """
                    UPDATE economy_progression.upgrade_purchase_operations
                    SET expected_level = :expectedLevel, updated_at = :updatedAt
                    WHERE id = :id AND status = :status
                """.trimIndent(),
            )
                .setParameter("expectedLevel", expectedLevel)
                .setParameter("updatedAt", now.toOffsetDateTime())
                .setParameter("id", operationId)
                .setParameter("status", PurchaseOperationStatus.PENDING.name)
                .executeUpdate()
        }
        return findOperation(operationId)
    }

    override fun hasSufficientFunds(operationId: UUID): Boolean {
        val operation = findOperation(operationId)
        return operation.status != PurchaseOperationStatus.PENDING ||
            walletBalance(operation.playerId) >= operation.priceCoins
    }

    override fun debit(operationId: UUID, now: Instant): UpgradePurchaseOperation {
        val operation = lockOperationAndWallet(operationId, now)
        if (operation.status != PurchaseOperationStatus.PENDING) {
            return operation
        }

        val balance = walletBalance(operation.playerId)
        if (balance < operation.priceCoins) {
            entityManager.createNativeQuery(
                """
                    UPDATE economy_progression.upgrade_purchase_operations
                    SET status = :status, failure_code = :failureCode, updated_at = :updatedAt
                    WHERE id = :id
                """.trimIndent(),
            )
                .setParameter("status", PurchaseOperationStatus.FAILED.name)
                .setParameter("failureCode", INSUFFICIENT_FUNDS_CODE)
                .setParameter("updatedAt", now.toOffsetDateTime())
                .setParameter("id", operationId)
                .executeUpdate()
            return findOperation(operationId)
        }

        insertWalletTransaction(
            playerId = operation.playerId,
            transactionType = UPGRADE_DEBIT_TRANSACTION_TYPE,
            amountCoins = -operation.priceCoins,
            operationReference = operation.id,
            now = now,
        )
        val updatedBalance = balance - operation.priceCoins
        updateWalletBalance(operation.playerId, updatedBalance, now)
        entityManager.createNativeQuery(
            """
                UPDATE economy_progression.upgrade_purchase_operations
                SET status = :status, response_balance_coins = :balanceCoins, updated_at = :updatedAt
                WHERE id = :id
            """.trimIndent(),
        )
            .setParameter("status", PurchaseOperationStatus.DEBITED.name)
            .setParameter("balanceCoins", updatedBalance)
            .setParameter("updatedAt", now.toOffsetDateTime())
            .setParameter("id", operationId)
            .executeUpdate()
        return findOperation(operationId)
    }

    override fun failBeforeDebit(
        operationId: UUID,
        failureCode: String,
        now: Instant,
    ): UpgradePurchaseOperation {
        val operation = lockOperationAndWallet(operationId, now)
        if (operation.status == PurchaseOperationStatus.PENDING) {
            entityManager.createNativeQuery(
                """
                    UPDATE economy_progression.upgrade_purchase_operations
                    SET status = :status, failure_code = :failureCode, updated_at = :updatedAt
                    WHERE id = :id
                """.trimIndent(),
            )
                .setParameter("status", PurchaseOperationStatus.FAILED.name)
                .setParameter("failureCode", failureCode)
                .setParameter("updatedAt", now.toOffsetDateTime())
                .setParameter("id", operationId)
                .executeUpdate()
        }
        return findOperation(operationId)
    }

    override fun requireCompensation(
        operationId: UUID,
        failureCode: String,
        now: Instant,
    ): UpgradePurchaseOperation {
        val operation = lockOperationAndWallet(operationId, now)
        if (operation.status == PurchaseOperationStatus.DEBITED) {
            entityManager.createNativeQuery(
                """
                    UPDATE economy_progression.upgrade_purchase_operations
                    SET status = :status, failure_code = :failureCode, updated_at = :updatedAt
                    WHERE id = :id
                """.trimIndent(),
            )
                .setParameter("status", PurchaseOperationStatus.COMPENSATION_REQUIRED.name)
                .setParameter("failureCode", failureCode)
                .setParameter("updatedAt", now.toOffsetDateTime())
                .setParameter("id", operationId)
                .executeUpdate()
        }
        return findOperation(operationId)
    }

    override fun compensate(operationId: UUID, now: Instant): UpgradePurchaseOperation {
        val operation = lockOperationAndWallet(operationId, now)
        if (operation.status != PurchaseOperationStatus.COMPENSATION_REQUIRED) {
            return operation
        }
        insertWalletTransaction(
            playerId = operation.playerId,
            transactionType = PURCHASE_REVERSAL_TRANSACTION_TYPE,
            amountCoins = operation.priceCoins,
            operationReference = operation.id,
            now = now,
        )
        val updatedBalance = Math.addExact(walletBalance(operation.playerId), operation.priceCoins)
        updateWalletBalance(operation.playerId, updatedBalance, now)
        entityManager.createNativeQuery(
            """
                UPDATE economy_progression.upgrade_purchase_operations
                SET status = :status, response_balance_coins = :balanceCoins, updated_at = :updatedAt
                WHERE id = :id
            """.trimIndent(),
        )
            .setParameter("status", PurchaseOperationStatus.COMPENSATED.name)
            .setParameter("balanceCoins", updatedBalance)
            .setParameter("updatedAt", now.toOffsetDateTime())
            .setParameter("id", operationId)
            .executeUpdate()
        return findOperation(operationId)
    }

    override fun complete(
        operationId: UUID,
        result: CollectionUpgradeResult,
        now: Instant,
    ): UpgradePurchaseOperation {
        val operation = lockOperationAndWallet(operationId, now)
        if (operation.status != PurchaseOperationStatus.DEBITED) {
            return operation
        }
        val updatedPricingRows = entityManager.createNativeQuery(
            """
                UPDATE economy_progression.monster_upgrade_pricing
                SET successful_upgrades = successful_upgrades + 1, updated_at = :updatedAt
                WHERE player_id = :playerId AND owned_monster_id = :ownedMonsterId
                  AND successful_upgrades = :successfulUpgrades
            """.trimIndent(),
        )
            .setParameter("updatedAt", now.toOffsetDateTime())
            .setParameter("playerId", operation.playerId)
            .setParameter("ownedMonsterId", operation.ownedMonsterId)
            .setParameter("successfulUpgrades", operation.successfulUpgradesBeforePurchase)
            .executeUpdate()
        check(updatedPricingRows == 1) { "Upgrade pricing count changed during a serialized purchase" }

        entityManager.createNativeQuery(
            """
                UPDATE economy_progression.upgrade_purchase_operations
                SET status = :status, collection_operation_id = :collectionOperationId,
                    new_level = :newLevel, updated_at = :updatedAt
                WHERE id = :id
            """.trimIndent(),
        )
            .setParameter("status", PurchaseOperationStatus.COMPLETED.name)
            .setParameter("collectionOperationId", result.collectionOperationId)
            .setParameter("newLevel", result.newLevel)
            .setParameter("updatedAt", now.toOffsetDateTime())
            .setParameter("id", operationId)
            .executeUpdate()
        return findOperation(operationId)
    }

    private fun lockPricingRow(playerId: UUID, ownedMonsterId: UUID, now: Instant): Int {
        entityManager.createNativeQuery(
            """
                INSERT INTO economy_progression.monster_upgrade_pricing
                    (player_id, owned_monster_id, successful_upgrades, updated_at)
                VALUES (:playerId, :ownedMonsterId, 0, :updatedAt)
                ON CONFLICT (player_id, owned_monster_id) DO NOTHING
            """.trimIndent(),
        )
            .setParameter("playerId", playerId)
            .setParameter("ownedMonsterId", ownedMonsterId)
            .setParameter("updatedAt", now.toOffsetDateTime())
            .executeUpdate()
        return entityManager.createNativeQuery(
            """
                SELECT successful_upgrades
                FROM economy_progression.monster_upgrade_pricing
                WHERE player_id = :playerId AND owned_monster_id = :ownedMonsterId
                FOR UPDATE
            """.trimIndent(),
        )
            .setParameter("playerId", playerId)
            .setParameter("ownedMonsterId", ownedMonsterId)
            .singleResult
            .let(::asInt)
    }

    private fun hasActivePurchase(playerId: UUID, ownedMonsterId: UUID): Boolean =
        entityManager.createNativeQuery(
            """
                SELECT EXISTS (
                    SELECT 1
                    FROM economy_progression.upgrade_purchase_operations
                    WHERE player_id = :playerId AND owned_monster_id = :ownedMonsterId
                      AND status IN (:pending, :debited, :compensationRequired)
                )
            """.trimIndent(),
        )
            .setParameter("playerId", playerId)
            .setParameter("ownedMonsterId", ownedMonsterId)
            .setParameter("pending", PurchaseOperationStatus.PENDING.name)
            .setParameter("debited", PurchaseOperationStatus.DEBITED.name)
            .setParameter("compensationRequired", PurchaseOperationStatus.COMPENSATION_REQUIRED.name)
            .singleResult
            .let { it as Boolean }

    private fun createAndLockWallet(playerId: UUID, now: Instant) {
        entityManager.createNativeQuery(
            """
                INSERT INTO economy_progression.wallets
                    (player_id, balance_coins, version, created_at, updated_at)
                VALUES (:playerId, 0, 0, :now, :now)
                ON CONFLICT (player_id) DO NOTHING
            """.trimIndent(),
        )
            .setParameter("playerId", playerId)
            .setParameter("now", now.toOffsetDateTime())
            .executeUpdate()
        entityManager.createNativeQuery(
            "SELECT player_id FROM economy_progression.wallets WHERE player_id = :playerId FOR UPDATE",
        )
            .setParameter("playerId", playerId)
            .singleResult
    }

    private fun lockOperationAndWallet(operationId: UUID, now: Instant): UpgradePurchaseOperation {
        val playerId = entityManager.createNativeQuery(
            "SELECT player_id FROM economy_progression.upgrade_purchase_operations WHERE id = :id",
        )
            .setParameter("id", operationId)
            .resultList
            .firstOrNull()
            ?.let(::asUuid)
            ?: throw IllegalStateException("Upgrade purchase operation does not exist")
        createAndLockWallet(playerId, now)
        return entityManager.createNativeQuery(
            """
                SELECT id, player_id, owned_monster_id, successful_upgrades_before_purchase,
                       price_coins, pricing_rule_version, idempotency_key, request_fingerprint,
                       status, failure_code, response_balance_coins, collection_operation_id,
                       expected_level, new_level
                FROM economy_progression.upgrade_purchase_operations
                WHERE id = :id
                FOR UPDATE
            """.trimIndent(),
        )
            .setParameter("id", operationId)
            .singleResult
            .let { (it as Array<*>).toUpgradePurchaseOperation() }
    }

    private fun findByIdempotencyKey(playerId: UUID, key: String): UpgradePurchaseOperation? =
        entityManager.createNativeQuery(
            """
                SELECT id, player_id, owned_monster_id, successful_upgrades_before_purchase,
                       price_coins, pricing_rule_version, idempotency_key, request_fingerprint,
                       status, failure_code, response_balance_coins, collection_operation_id,
                       expected_level, new_level
                FROM economy_progression.upgrade_purchase_operations
                WHERE player_id = :playerId AND idempotency_key = :idempotencyKey
            """.trimIndent(),
        )
            .setParameter("playerId", playerId)
            .setParameter("idempotencyKey", key)
            .resultList
            .firstOrNull()
            ?.let { (it as Array<*>).toUpgradePurchaseOperation() }

    private fun findOperation(operationId: UUID): UpgradePurchaseOperation =
        entityManager.createNativeQuery(
            """
                SELECT id, player_id, owned_monster_id, successful_upgrades_before_purchase,
                       price_coins, pricing_rule_version, idempotency_key, request_fingerprint,
                       status, failure_code, response_balance_coins, collection_operation_id,
                       expected_level, new_level
                FROM economy_progression.upgrade_purchase_operations
                WHERE id = :id
            """.trimIndent(),
        )
            .setParameter("id", operationId)
            .singleResult
            .let { (it as Array<*>).toUpgradePurchaseOperation() }

    private fun walletBalance(playerId: UUID): Long =
        (entityManager.createNativeQuery(
            "SELECT balance_coins FROM economy_progression.wallets WHERE player_id = :playerId",
        )
            .setParameter("playerId", playerId)
            .singleResult as Number).toLong()

    private fun insertWalletTransaction(
        playerId: UUID,
        transactionType: String,
        amountCoins: Long,
        operationReference: UUID,
        now: Instant,
    ) {
        entityManager.createNativeQuery(
            """
                INSERT INTO economy_progression.wallet_transactions
                    (id, player_id, transaction_type, amount_coins, operation_reference, created_at)
                VALUES (:id, :playerId, :transactionType, :amountCoins, :operationReference, :createdAt)
            """.trimIndent(),
        )
            .setParameter("id", UUID.randomUUID())
            .setParameter("playerId", playerId)
            .setParameter("transactionType", transactionType)
            .setParameter("amountCoins", amountCoins)
            .setParameter("operationReference", operationReference)
            .setParameter("createdAt", now.toOffsetDateTime())
            .executeUpdate()
    }

    private fun updateWalletBalance(playerId: UUID, balance: Long, now: Instant) {
        entityManager.createNativeQuery(
            """
                UPDATE economy_progression.wallets
                SET balance_coins = :balanceCoins, version = version + 1, updated_at = :updatedAt
                WHERE player_id = :playerId
            """.trimIndent(),
        )
            .setParameter("balanceCoins", balance)
            .setParameter("updatedAt", now.toOffsetDateTime())
            .setParameter("playerId", playerId)
            .executeUpdate()
    }

    private fun Array<*>.toUpgradePurchaseOperation(): UpgradePurchaseOperation = UpgradePurchaseOperation(
        id = asUuid(this[0]),
        playerId = asUuid(this[1]),
        ownedMonsterId = asUuid(this[2]),
        successfulUpgradesBeforePurchase = asInt(this[3]),
        priceCoins = asLong(this[4]),
        pricingRuleVersion = this[5].toString(),
        idempotencyKey = this[6].toString(),
        requestFingerprint = this[7].toString(),
        status = PurchaseOperationStatus.valueOf(this[8].toString()),
        failureCode = this[9]?.toString(),
        responseBalanceCoins = (this[10] as? Number)?.toLong(),
        collectionOperationId = this[11]?.let(::asUuid),
        expectedLevel = (this[12] as? Number)?.toInt(),
        newLevel = (this[13] as? Number)?.toInt(),
    )

    private fun asUuid(value: Any?): UUID = when (value) {
        is UUID -> value
        is String -> UUID.fromString(value)
        else -> throw IllegalStateException("Expected a UUID from the Economy database")
    }

    private fun asInt(value: Any?): Int = (value as? Number)?.toInt()
        ?: throw IllegalStateException("Expected an integer from the Economy database")

    private fun asLong(value: Any?): Long = (value as? Number)?.toLong()
        ?: throw IllegalStateException("Expected a long integer from the Economy database")

    private fun Instant.toOffsetDateTime(): OffsetDateTime = atOffset(ZoneOffset.UTC)

    companion object {
        private const val UPGRADE_DEBIT_TRANSACTION_TYPE = "LEVEL_UPGRADE_PURCHASE"
        private const val PURCHASE_REVERSAL_TRANSACTION_TYPE = "PURCHASE_REVERSAL"
        private const val INSUFFICIENT_FUNDS_CODE = "INSUFFICIENT_FUNDS"
    }
}
