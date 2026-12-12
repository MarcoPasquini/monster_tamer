package it.uni.monstertamer.economy.adapter.outbound.persistence.repository

import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.MonsterUpgradePricingId
import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.MonsterUpgradePricingJpaEntity
import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.UpgradePurchaseOperationJpaEntity
import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.WalletJpaEntity
import it.uni.monstertamer.economy.adapter.outbound.persistence.mapper.EconomyPersistenceMapper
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
import jakarta.persistence.LockModeType
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@ApplicationScoped
class JpaUpgradePurchaseRepository(
    private val entityManager: EntityManager,
) : UpgradePurchaseRepository {
    override fun pricingState(playerId: UUID, ownedMonsterId: UUID): UpgradePricingState {
        val pricing = entityManager.find(
            MonsterUpgradePricingJpaEntity::class.java,
            MonsterUpgradePricingId(playerId, ownedMonsterId),
        )
        return UpgradePricingState(
            successfulUpgrades = pricing?.successfulUpgrades ?: 0,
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
        WalletPersistenceSupport.createAndLockWallet(entityManager, playerId, now)
        findByIdempotencyKey(playerId, idempotencyKey)?.let { existing ->
            if (existing.requestFingerprint != requestFingerprint) {
                throw IdempotencyKeyReusedException()
            }
            return EconomyPersistenceMapper.toDomain(existing)
        }

        val pricing = lockPricingRow(playerId, ownedMonsterId, now)
        if (pricing.successfulUpgrades != expectedSuccessfulUpgrades) {
            throw UpgradeQuoteConflictException("UPGRADE_QUOTE_EXPIRED")
        }
        if (hasActivePurchase(playerId, ownedMonsterId)) {
            throw UpgradePurchaseInProgressException()
        }

        val entity = UpgradePurchaseOperationJpaEntity().apply {
            id = operationId
            this.playerId = playerId
            this.ownedMonsterId = ownedMonsterId
            successfulUpgradesBeforePurchase = pricing.successfulUpgrades
            priceCoins = rule.priceAfter(pricing.successfulUpgrades)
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

    override fun debit(operationId: UUID, expectedLevel: Int, now: Instant): UpgradePurchaseOperation {
        val (wallet, operation) = lockWalletAndOperation(operationId, now)
        if (operation.status != PurchaseOperationStatus.PENDING) {
            return EconomyPersistenceMapper.toDomain(operation)
        }

        operation.expectedLevel = expectedLevel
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
    ): UpgradePurchaseOperation {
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
    ): UpgradePurchaseOperation {
        val (_, operation) = lockWalletAndOperation(operationId, now)
        if (operation.status == PurchaseOperationStatus.DEBITED) {
            operation.status = PurchaseOperationStatus.COMPENSATION_REQUIRED
            operation.failureCode = failureCode
            operation.updatedAt = now
            entityManager.flush()
        }
        return EconomyPersistenceMapper.toDomain(operation)
    }

    override fun compensate(operationId: UUID, now: Instant): UpgradePurchaseOperation {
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
        result: CollectionUpgradeResult,
        now: Instant,
    ): UpgradePurchaseOperation {
        val (_, operation) = lockWalletAndOperation(operationId, now)
        if (operation.status != PurchaseOperationStatus.DEBITED) {
            return EconomyPersistenceMapper.toDomain(operation)
        }

        val pricing = lockPricingRow(operation.playerId, operation.ownedMonsterId, now)
        pricing.successfulUpgrades = Math.addExact(operation.successfulUpgradesBeforePurchase, 1)
        pricing.updatedAt = now

        operation.status = PurchaseOperationStatus.COMPLETED
        operation.collectionOperationId = result.collectionOperationId
        operation.newLevel = result.newLevel
        operation.updatedAt = now
        entityManager.flush()
        return EconomyPersistenceMapper.toDomain(operation)
    }

    private fun lockPricingRow(
        playerId: UUID,
        ownedMonsterId: UUID,
        now: Instant,
    ): MonsterUpgradePricingJpaEntity {
        entityManager.createNativeQuery(
            """
                INSERT INTO economy_progression.monster_upgrade_pricing
                    (player_id, owned_monster_id, successful_upgrades, updated_at)
                VALUES (:playerId, :ownedMonsterId, 0, :now)
                ON CONFLICT (player_id, owned_monster_id) DO NOTHING
            """.trimIndent(),
        )
            .setParameter("playerId", playerId)
            .setParameter("ownedMonsterId", ownedMonsterId)
            .setParameter("now", now.atOffset(ZoneOffset.UTC))
            .executeUpdate()

        return entityManager.find(
            MonsterUpgradePricingJpaEntity::class.java,
            MonsterUpgradePricingId(playerId, ownedMonsterId),
            LockModeType.PESSIMISTIC_WRITE,
        ) ?: throw IllegalStateException("Upgrade pricing row could not be locked for monster $ownedMonsterId")
    }

    private fun hasActivePurchase(playerId: UUID, ownedMonsterId: UUID): Boolean =
        entityManager.createNativeQuery(
            """
                SELECT 1
                FROM economy_progression.upgrade_purchase_operations
                WHERE player_id = :playerId
                  AND owned_monster_id = :ownedMonsterId
                  AND status IN ('PENDING', 'DEBITED', 'COMPENSATION_REQUIRED')
                LIMIT 1
            """.trimIndent(),
        )
            .setParameter("playerId", playerId)
            .setParameter("ownedMonsterId", ownedMonsterId)
            .resultList
            .isNotEmpty()

    private fun findByIdempotencyKey(playerId: UUID, idempotencyKey: String): UpgradePurchaseOperationJpaEntity? =
        entityManager.createQuery(
            """
                SELECT o
                FROM UpgradePurchaseOperationJpaEntity o
                WHERE o.playerId = :playerId
                  AND o.idempotencyKey = :idempotencyKey
            """.trimIndent(),
            UpgradePurchaseOperationJpaEntity::class.java,
        )
            .setParameter("playerId", playerId)
            .setParameter("idempotencyKey", idempotencyKey)
            .resultList
            .firstOrNull()

    private fun findEntity(operationId: UUID): UpgradePurchaseOperationJpaEntity =
        entityManager.find(UpgradePurchaseOperationJpaEntity::class.java, operationId)
            ?: throw IllegalStateException("Upgrade purchase operation $operationId does not exist")

    private fun lockWalletAndOperation(
        operationId: UUID,
        now: Instant,
    ): Pair<WalletJpaEntity, UpgradePurchaseOperationJpaEntity> {
        val playerId = entityManager.createQuery(
            "SELECT o.playerId FROM UpgradePurchaseOperationJpaEntity o WHERE o.id = :id",
            UUID::class.java,
        )
            .setParameter("id", operationId)
            .resultList
            .firstOrNull()
            ?: throw IllegalStateException("Upgrade purchase operation $operationId does not exist")
        val wallet = WalletPersistenceSupport.createAndLockWallet(entityManager, playerId, now)
        val operation = entityManager.find(
            UpgradePurchaseOperationJpaEntity::class.java,
            operationId,
            LockModeType.PESSIMISTIC_WRITE,
        ) ?: throw IllegalStateException("Upgrade purchase operation $operationId does not exist")
        return wallet to operation
    }

    companion object {
        private const val PURCHASE_DEBIT_TRANSACTION_TYPE = "LEVEL_UPGRADE_PURCHASE"
        private const val PURCHASE_REVERSAL_TRANSACTION_TYPE = "PURCHASE_REVERSAL"
        private const val INSUFFICIENT_FUNDS_CODE = "INSUFFICIENT_FUNDS"
        private const val DEFAULT_RECOVERY_DELAY_SECONDS = 30L
    }
}
