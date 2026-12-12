package it.uni.monstertamer.economy.adapter.outbound.persistence.repository

import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.PurchaseOperationJpaEntity
import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.WalletJpaEntity
import it.uni.monstertamer.economy.adapter.outbound.persistence.mapper.EconomyPersistenceMapper
import it.uni.monstertamer.economy.application.exception.IdempotencyKeyReusedException
import it.uni.monstertamer.economy.application.port.outbound.CollectionHealResult
import it.uni.monstertamer.economy.application.port.outbound.HealPurchaseRepository
import it.uni.monstertamer.economy.application.port.outbound.PurchaseOperation
import it.uni.monstertamer.economy.application.port.outbound.PurchaseOperationStatus
import it.uni.monstertamer.economy.domain.model.PotionRule
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import java.time.Instant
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
        WalletPersistenceSupport.createAndLockWallet(entityManager, playerId, now)
        findByIdempotencyKey(playerId, idempotencyKey)?.let { existing ->
            if (existing.requestFingerprint != requestFingerprint) {
                throw IdempotencyKeyReusedException()
            }
            return EconomyPersistenceMapper.toDomain(existing)
        }

        val entity = PurchaseOperationJpaEntity().apply {
            id = operationId
            this.playerId = playerId
            operationType = HEAL_OPERATION_TYPE
            this.ownedMonsterId = ownedMonsterId
            potionTier = rule.tier
            priceCoins = rule.priceCoins
            healAmountHp = rule.healAmountHp
            pricingRuleVersion = rule.version
            this.idempotencyKey = idempotencyKey
            this.requestFingerprint = requestFingerprint
            status = PurchaseOperationStatus.PENDING
            createdAt = now
            updatedAt = now
            nextAttemptAt = now.plusSeconds(DEFAULT_RECOVERY_DELAY_SECONDS)
        }
        entityManager.persist(entity)
        entityManager.flush()
        return EconomyPersistenceMapper.toDomain(entity)
    }

    override fun hasSufficientFunds(operationId: UUID): Boolean {
        val operation = findEntity(operationId)
        return operation.status != PurchaseOperationStatus.PENDING ||
            WalletPersistenceSupport.walletBalance(entityManager, operation.playerId) >= operation.priceCoins
    }

    override fun debit(operationId: UUID, now: Instant): PurchaseOperation {
        val (wallet, operation) = lockWalletAndOperation(operationId, now)
        if (operation.status != PurchaseOperationStatus.PENDING) {
            return EconomyPersistenceMapper.toDomain(operation)
        }

        if (wallet.balanceCoins < operation.priceCoins) {
            operation.status = PurchaseOperationStatus.FAILED
            operation.failureCode = INSUFFICIENT_FUNDS_CODE
            operation.updatedAt = now
            entityManager.flush()
            return EconomyPersistenceMapper.toDomain(operation)
        }

        WalletPersistenceSupport.recordTransaction(
            entityManager = entityManager,
            playerId = operation.playerId,
            transactionType = PURCHASE_DEBIT_TRANSACTION_TYPE,
            amountCoins = -operation.priceCoins,
            operationReference = operation.id,
            now = now,
        )
        wallet.balanceCoins -= operation.priceCoins
        wallet.version += 1L
        wallet.updatedAt = now

        operation.status = PurchaseOperationStatus.DEBITED
        operation.responseBalanceCoins = wallet.balanceCoins
        operation.updatedAt = now
        entityManager.flush()
        return EconomyPersistenceMapper.toDomain(operation)
    }

    override fun failBeforeDebit(
        operationId: UUID,
        failureCode: String,
        now: Instant,
    ): PurchaseOperation {
        val (_, operation) = lockWalletAndOperation(operationId, now)
        if (operation.status == PurchaseOperationStatus.PENDING) {
            operation.status = PurchaseOperationStatus.FAILED
            operation.failureCode = failureCode
            operation.updatedAt = now
            entityManager.flush()
        }
        return EconomyPersistenceMapper.toDomain(operation)
    }

    override fun requireCompensation(
        operationId: UUID,
        failureCode: String,
        now: Instant,
    ): PurchaseOperation {
        val (_, operation) = lockWalletAndOperation(operationId, now)
        if (operation.status == PurchaseOperationStatus.DEBITED) {
            operation.status = PurchaseOperationStatus.COMPENSATION_REQUIRED
            operation.failureCode = failureCode
            operation.updatedAt = now
            entityManager.flush()
        }
        return EconomyPersistenceMapper.toDomain(operation)
    }

    override fun compensate(operationId: UUID, now: Instant): PurchaseOperation {
        val (wallet, operation) = lockWalletAndOperation(operationId, now)
        if (operation.status != PurchaseOperationStatus.COMPENSATION_REQUIRED) {
            return EconomyPersistenceMapper.toDomain(operation)
        }

        WalletPersistenceSupport.recordTransaction(
            entityManager = entityManager,
            playerId = operation.playerId,
            transactionType = PURCHASE_REVERSAL_TRANSACTION_TYPE,
            amountCoins = operation.priceCoins,
            operationReference = operation.id,
            now = now,
        )
        wallet.balanceCoins = Math.addExact(wallet.balanceCoins, operation.priceCoins)
        wallet.version += 1L
        wallet.updatedAt = now

        operation.status = PurchaseOperationStatus.COMPENSATED
        operation.responseBalanceCoins = wallet.balanceCoins
        operation.updatedAt = now
        entityManager.flush()
        return EconomyPersistenceMapper.toDomain(operation)
    }

    override fun complete(
        operationId: UUID,
        result: CollectionHealResult,
        now: Instant,
    ): PurchaseOperation {
        val (_, operation) = lockWalletAndOperation(operationId, now)
        if (operation.status != PurchaseOperationStatus.DEBITED) {
            return EconomyPersistenceMapper.toDomain(operation)
        }

        operation.status = PurchaseOperationStatus.COMPLETED
        operation.collectionOperationId = result.collectionOperationId
        operation.healedAmountHp = result.healedAmountHp
        operation.currentHp = result.currentHp
        operation.maxHp = result.maxHp
        operation.updatedAt = now
        entityManager.flush()
        return EconomyPersistenceMapper.toDomain(operation)
    }

    private fun findByIdempotencyKey(playerId: UUID, idempotencyKey: String): PurchaseOperationJpaEntity? =
        entityManager.createQuery(
            """
                SELECT o
                FROM PurchaseOperationJpaEntity o
                WHERE o.playerId = :playerId
                  AND o.operationType = :operationType
                  AND o.idempotencyKey = :idempotencyKey
            """.trimIndent(),
            PurchaseOperationJpaEntity::class.java,
        )
            .setParameter("playerId", playerId)
            .setParameter("operationType", HEAL_OPERATION_TYPE)
            .setParameter("idempotencyKey", idempotencyKey)
            .resultList
            .firstOrNull()

    private fun findEntity(operationId: UUID): PurchaseOperationJpaEntity =
        entityManager.find(PurchaseOperationJpaEntity::class.java, operationId)
            ?: throw IllegalStateException("Healing purchase operation $operationId does not exist")

    private fun lockWalletAndOperation(
        operationId: UUID,
        now: Instant,
    ): Pair<WalletJpaEntity, PurchaseOperationJpaEntity> {
        val playerId = entityManager.createQuery(
            "SELECT o.playerId FROM PurchaseOperationJpaEntity o WHERE o.id = :id",
            UUID::class.java,
        )
            .setParameter("id", operationId)
            .resultList
            .firstOrNull()
            ?: throw IllegalStateException("Healing purchase operation $operationId does not exist")
        val wallet = WalletPersistenceSupport.createAndLockWallet(entityManager, playerId, now)
        val operation = entityManager.find(
            PurchaseOperationJpaEntity::class.java,
            operationId,
            LockModeType.PESSIMISTIC_WRITE,
        ) ?: throw IllegalStateException("Healing purchase operation $operationId does not exist")
        return wallet to operation
    }

    companion object {
        private const val HEAL_OPERATION_TYPE = "HEAL"
        private const val PURCHASE_DEBIT_TRANSACTION_TYPE = "POTION_PURCHASE"
        private const val PURCHASE_REVERSAL_TRANSACTION_TYPE = "PURCHASE_REVERSAL"
        private const val INSUFFICIENT_FUNDS_CODE = "INSUFFICIENT_FUNDS"
        private const val DEFAULT_RECOVERY_DELAY_SECONDS = 30L
    }
}
