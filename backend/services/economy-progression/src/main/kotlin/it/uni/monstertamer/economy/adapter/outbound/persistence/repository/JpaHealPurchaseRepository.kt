package it.uni.monstertamer.economy.adapter.outbound.persistence.repository

import it.uni.monstertamer.economy.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.economy.application.port.outbound.CollectionHealResult
import it.uni.monstertamer.economy.application.port.outbound.HealPurchaseRepository
import it.uni.monstertamer.economy.application.port.outbound.PurchaseOperation
import it.uni.monstertamer.economy.application.port.outbound.PurchaseOperationStatus
import it.uni.monstertamer.economy.domain.model.PotionRule
import it.uni.monstertamer.economy.domain.model.PotionTier
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import java.time.Instant
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

@ApplicationScoped
class JpaHealPurchaseRepository(
    private val entityManager: EntityManager,
) : HealPurchaseRepository {
    override fun begin(
        operationId: UUID,
        playerId: UUID,
        ownedMonsterId: UUID,
        rule: PotionRule,
        idempotencyKey: String,
        requestFingerprint: String,
        now: Instant,
    ): PurchaseOperation {
        createAndLockWallet(playerId, now)
        val existing = findByIdempotencyKey(playerId, idempotencyKey)
        if (existing != null) {
            if (existing.requestFingerprint != requestFingerprint) {
                throw IdempotencyKeyReusedException()
            }
            return existing
        }

        entityManager.createNativeQuery(
            """
                INSERT INTO economy_progression.purchase_operations
                    (id, player_id, operation_type, owned_monster_id, potion_tier,
                     price_coins, heal_amount_hp, pricing_rule_version, idempotency_key,
                     request_fingerprint, status, created_at, updated_at)
                VALUES (:id, :playerId, :operationType, :ownedMonsterId, :potionTier,
                        :priceCoins, :healAmountHp, :ruleVersion, :idempotencyKey,
                        :requestFingerprint, :status, :createdAt, :updatedAt)
            """.trimIndent(),
        )
            .setParameter("id", operationId)
            .setParameter("playerId", playerId)
            .setParameter("operationType", HEAL_OPERATION_TYPE)
            .setParameter("ownedMonsterId", ownedMonsterId)
            .setParameter("potionTier", rule.tier.name)
            .setParameter("priceCoins", rule.priceCoins)
            .setParameter("healAmountHp", rule.healAmountHp)
            .setParameter("ruleVersion", rule.version)
            .setParameter("idempotencyKey", idempotencyKey)
            .setParameter("requestFingerprint", requestFingerprint)
            .setParameter("status", PurchaseOperationStatus.PENDING.name)
            .setParameter("createdAt", now.toOffsetDateTime())
            .setParameter("updatedAt", now.toOffsetDateTime())
            .executeUpdate()
        return findOperation(operationId)
    }

    override fun hasSufficientFunds(operationId: UUID): Boolean {
        val operation = findOperation(operationId)
        return operation.status != PurchaseOperationStatus.PENDING ||
            walletBalance(operation.playerId) >= operation.priceCoins
    }

    override fun debit(operationId: UUID, now: Instant): PurchaseOperation {
        val operation = lockOperationAndWallet(operationId, now)
        if (operation.status != PurchaseOperationStatus.PENDING) {
            return operation
        }

        val balance = walletBalance(operation.playerId)
        if (balance < operation.priceCoins) {
            entityManager.createNativeQuery(
                """
                    UPDATE economy_progression.purchase_operations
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

        entityManager.createNativeQuery(
            """
                INSERT INTO economy_progression.wallet_transactions
                    (id, player_id, transaction_type, amount_coins, operation_reference, created_at)
                VALUES (:id, :playerId, :transactionType, :amountCoins, :operationReference, :createdAt)
            """.trimIndent(),
        )
            .setParameter("id", UUID.randomUUID())
            .setParameter("playerId", operation.playerId)
            .setParameter("transactionType", PURCHASE_DEBIT_TRANSACTION_TYPE)
            .setParameter("amountCoins", -operation.priceCoins)
            .setParameter("operationReference", operation.id)
            .setParameter("createdAt", now.toOffsetDateTime())
            .executeUpdate()

        val updatedBalance = balance - operation.priceCoins
        entityManager.createNativeQuery(
            """
                UPDATE economy_progression.wallets
                SET balance_coins = :balanceCoins, version = version + 1, updated_at = :updatedAt
                WHERE player_id = :playerId
            """.trimIndent(),
        )
            .setParameter("balanceCoins", updatedBalance)
            .setParameter("updatedAt", now.toOffsetDateTime())
            .setParameter("playerId", operation.playerId)
            .executeUpdate()

        entityManager.createNativeQuery(
            """
                UPDATE economy_progression.purchase_operations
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
    ): PurchaseOperation {
        val operation = lockOperationAndWallet(operationId, now)
        if (operation.status == PurchaseOperationStatus.PENDING) {
            entityManager.createNativeQuery(
                """
                    UPDATE economy_progression.purchase_operations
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
    ): PurchaseOperation {
        val operation = lockOperationAndWallet(operationId, now)
        if (operation.status == PurchaseOperationStatus.DEBITED) {
            entityManager.createNativeQuery(
                """
                    UPDATE economy_progression.purchase_operations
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

    override fun compensate(operationId: UUID, now: Instant): PurchaseOperation {
        val operation = lockOperationAndWallet(operationId, now)
        if (operation.status != PurchaseOperationStatus.COMPENSATION_REQUIRED) {
            return operation
        }
        entityManager.createNativeQuery(
            """
                INSERT INTO economy_progression.wallet_transactions
                    (id, player_id, transaction_type, amount_coins, operation_reference, created_at)
                VALUES (:id, :playerId, :transactionType, :amountCoins, :operationReference, :createdAt)
            """.trimIndent(),
        )
            .setParameter("id", UUID.randomUUID())
            .setParameter("playerId", operation.playerId)
            .setParameter("transactionType", PURCHASE_REVERSAL_TRANSACTION_TYPE)
            .setParameter("amountCoins", operation.priceCoins)
            .setParameter("operationReference", operation.id)
            .setParameter("createdAt", now.toOffsetDateTime())
            .executeUpdate()

        val updatedBalance = Math.addExact(walletBalance(operation.playerId), operation.priceCoins)
        entityManager.createNativeQuery(
            """
                UPDATE economy_progression.wallets
                SET balance_coins = :balanceCoins, version = version + 1, updated_at = :updatedAt
                WHERE player_id = :playerId
            """.trimIndent(),
        )
            .setParameter("balanceCoins", updatedBalance)
            .setParameter("updatedAt", now.toOffsetDateTime())
            .setParameter("playerId", operation.playerId)
            .executeUpdate()

        entityManager.createNativeQuery(
            """
                UPDATE economy_progression.purchase_operations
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
        result: CollectionHealResult,
        now: Instant,
    ): PurchaseOperation {
        val operation = lockOperationAndWallet(operationId, now)
        if (operation.status != PurchaseOperationStatus.DEBITED) {
            return operation
        }
        entityManager.createNativeQuery(
            """
                UPDATE economy_progression.purchase_operations
                SET status = :status,
                    collection_operation_id = :collectionOperationId,
                    healed_amount_hp = :healedAmountHp,
                    current_hp = :currentHp,
                    max_hp = :maxHp,
                    updated_at = :updatedAt
                WHERE id = :id
            """.trimIndent(),
        )
            .setParameter("status", PurchaseOperationStatus.COMPLETED.name)
            .setParameter("collectionOperationId", result.collectionOperationId)
            .setParameter("healedAmountHp", result.healedAmountHp)
            .setParameter("currentHp", result.currentHp)
            .setParameter("maxHp", result.maxHp)
            .setParameter("updatedAt", now.toOffsetDateTime())
            .setParameter("id", operationId)
            .executeUpdate()
        return findOperation(operationId)
    }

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

    private fun walletBalance(playerId: UUID): Long =
        (entityManager.createNativeQuery(
            "SELECT balance_coins FROM economy_progression.wallets WHERE player_id = :playerId",
        )
            .setParameter("playerId", playerId)
            .singleResult as Number).toLong()

    private fun findByIdempotencyKey(playerId: UUID, idempotencyKey: String): PurchaseOperation? =
        entityManager.createNativeQuery(
            """
                SELECT id, player_id, owned_monster_id, potion_tier, price_coins, heal_amount_hp,
                       pricing_rule_version, idempotency_key, request_fingerprint, status, failure_code,
                       response_balance_coins, collection_operation_id, healed_amount_hp, current_hp, max_hp
                FROM economy_progression.purchase_operations
                WHERE player_id = :playerId AND operation_type = :operationType AND idempotency_key = :idempotencyKey
            """.trimIndent(),
        )
            .setParameter("playerId", playerId)
            .setParameter("operationType", HEAL_OPERATION_TYPE)
            .setParameter("idempotencyKey", idempotencyKey)
            .resultList
            .firstOrNull()
            ?.let { (it as Array<*>).toPurchaseOperation() }

    private fun findOperation(operationId: UUID): PurchaseOperation =
        entityManager.createNativeQuery(
            """
                SELECT id, player_id, owned_monster_id, potion_tier, price_coins, heal_amount_hp,
                       pricing_rule_version, idempotency_key, request_fingerprint, status, failure_code,
                       response_balance_coins, collection_operation_id, healed_amount_hp, current_hp, max_hp
                FROM economy_progression.purchase_operations
                WHERE id = :id
            """.trimIndent(),
        )
            .setParameter("id", operationId)
            .singleResult
            .let { (it as Array<*>).toPurchaseOperation() }

    private fun lockOperationAndWallet(operationId: UUID, now: Instant): PurchaseOperation {
        val playerId = entityManager.createNativeQuery(
            "SELECT player_id FROM economy_progression.purchase_operations WHERE id = :id",
        )
            .setParameter("id", operationId)
            .resultList
            .firstOrNull()
            ?.let(::asUuid)
            ?: throw IllegalStateException("Healing purchase operation does not exist")
        createAndLockWallet(playerId, now)
        return entityManager.createNativeQuery(
            """
                SELECT id, player_id, owned_monster_id, potion_tier, price_coins, heal_amount_hp,
                       pricing_rule_version, idempotency_key, request_fingerprint, status, failure_code,
                       response_balance_coins, collection_operation_id, healed_amount_hp, current_hp, max_hp
                FROM economy_progression.purchase_operations
                WHERE id = :id
                FOR UPDATE
            """.trimIndent(),
        )
            .setParameter("id", operationId)
            .singleResult
            .let { (it as Array<*>).toPurchaseOperation() }
    }

    private fun Array<*>.toPurchaseOperation(): PurchaseOperation = PurchaseOperation(
        id = asUuid(this[0]),
        playerId = asUuid(this[1]),
        ownedMonsterId = asUuid(this[2]),
        potionTier = PotionTier.valueOf(this[3].toString()),
        priceCoins = asLong(this[4]),
        healAmountHp = asLong(this[5]).toInt(),
        pricingRuleVersion = this[6].toString(),
        idempotencyKey = this[7].toString(),
        requestFingerprint = this[8].toString(),
        status = PurchaseOperationStatus.valueOf(this[9].toString()),
        failureCode = this[10]?.toString(),
        responseBalanceCoins = (this[11] as? Number)?.toLong(),
        collectionOperationId = this[12]?.let(::asUuid),
        healedAmountHp = (this[13] as? Number)?.toInt(),
        currentHp = (this[14] as? Number)?.toInt(),
        maxHp = (this[15] as? Number)?.toInt(),
    )

    private fun asUuid(value: Any?): UUID = when (value) {
        is UUID -> value
        is String -> UUID.fromString(value)
        else -> throw IllegalStateException("Expected a UUID from the Economy database")
    }

    private fun asLong(value: Any?): Long = (value as? Number)?.toLong()
        ?: throw IllegalStateException("Expected an integer from the Economy database")

    private fun Instant.toOffsetDateTime(): OffsetDateTime = atOffset(ZoneOffset.UTC)

    companion object {
        private const val HEAL_OPERATION_TYPE = "HEAL"
        private const val PURCHASE_DEBIT_TRANSACTION_TYPE = "POTION_PURCHASE"
        private const val PURCHASE_REVERSAL_TRANSACTION_TYPE = "PURCHASE_REVERSAL"
        private const val INSUFFICIENT_FUNDS_CODE = "INSUFFICIENT_FUNDS"
    }
}
