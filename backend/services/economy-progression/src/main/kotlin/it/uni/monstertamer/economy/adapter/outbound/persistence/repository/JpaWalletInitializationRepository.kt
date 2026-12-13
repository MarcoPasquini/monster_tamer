package it.uni.monstertamer.economy.adapter.outbound.persistence.repository

import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.WalletInitializationOperationJpaEntity
import it.uni.monstertamer.economy.application.port.outbound.StoredWalletInitialization
import it.uni.monstertamer.economy.application.port.outbound.WalletInitializationRepository
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

@ApplicationScoped
class JpaWalletInitializationRepository(
    private val entityManager: EntityManager,
) : WalletInitializationRepository {
    override fun findByIdempotencyKey(idempotencyKey: String): StoredWalletInitialization? =
        entityManager.createQuery(
            "SELECT o FROM WalletInitializationOperationJpaEntity o WHERE o.idempotencyKey = :idempotencyKey",
            WalletInitializationOperationJpaEntity::class.java,
        )
            .setParameter("idempotencyKey", idempotencyKey)
            .resultList
            .firstOrNull()
            ?.toStored()

    override fun ensureWalletAndRecordOperation(
        operationId: UUID,
        playerId: UUID,
        idempotencyKey: String,
        requestFingerprint: String,
        now: Instant,
    ): StoredWalletInitialization? {
        val wallet = WalletPersistenceSupport.createAndLockWallet(entityManager, playerId, now)
        val inserted = entityManager.createNativeQuery(
            """
                INSERT INTO economy_progression.wallet_initialization_operations
                    (id, player_id, idempotency_key, request_fingerprint, wallet_balance_coins, created_at)
                VALUES (:id, :playerId, :idempotencyKey, :requestFingerprint, :walletBalanceCoins, :createdAt)
                ON CONFLICT (idempotency_key) DO NOTHING
            """.trimIndent(),
        )
            .setParameter("id", operationId)
            .setParameter("playerId", playerId)
            .setParameter("idempotencyKey", idempotencyKey)
            .setParameter("requestFingerprint", requestFingerprint)
            .setParameter("walletBalanceCoins", wallet.balanceCoins)
            .setParameter("createdAt", now.atOffset(ZoneOffset.UTC))
            .executeUpdate()

        return if (inserted == 1) {
            StoredWalletInitialization(
                operationId = operationId,
                playerId = playerId,
                idempotencyKey = idempotencyKey,
                requestFingerprint = requestFingerprint,
                walletBalanceCoins = wallet.balanceCoins,
                createdAt = now,
            )
        } else {
            null
        }
    }

    private fun WalletInitializationOperationJpaEntity.toStored(): StoredWalletInitialization =
        StoredWalletInitialization(
            operationId = id,
            playerId = playerId,
            idempotencyKey = idempotencyKey,
            requestFingerprint = requestFingerprint,
            walletBalanceCoins = walletBalanceCoins,
            createdAt = createdAt,
        )
}
