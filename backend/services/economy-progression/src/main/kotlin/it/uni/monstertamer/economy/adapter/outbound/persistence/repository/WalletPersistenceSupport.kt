package it.uni.monstertamer.economy.adapter.outbound.persistence.repository

import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.WalletJpaEntity
import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.WalletTransactionJpaEntity
import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import java.time.Instant
import java.time.ZoneOffset
import java.util.UUID

internal object WalletPersistenceSupport {
    private const val INITIAL_BALANCE_COINS = 0L
    private const val INITIAL_WALLET_VERSION = 0L

    fun createAndLockWallet(entityManager: EntityManager, playerId: UUID, now: Instant): WalletJpaEntity {
        entityManager.createNativeQuery(
            """
                INSERT INTO economy_progression.wallets
                    (player_id, balance_coins, version, created_at, updated_at)
                VALUES (:playerId, :balanceCoins, :version, :now, :now)
                ON CONFLICT (player_id) DO NOTHING
            """.trimIndent(),
        )
            .setParameter("playerId", playerId)
            .setParameter("balanceCoins", INITIAL_BALANCE_COINS)
            .setParameter("version", INITIAL_WALLET_VERSION)
            .setParameter("now", now.atOffset(ZoneOffset.UTC))
            .executeUpdate()

        return entityManager.find(WalletJpaEntity::class.java, playerId, LockModeType.PESSIMISTIC_WRITE)
            ?: throw IllegalStateException("Wallet row could not be locked for player $playerId")
    }

    fun walletBalance(entityManager: EntityManager, playerId: UUID): Long =
        entityManager.createQuery(
            "SELECT w.balanceCoins FROM WalletJpaEntity w WHERE w.playerId = :playerId",
            Long::class.javaObjectType,
        )
            .setParameter("playerId", playerId)
            .resultList
            .firstOrNull()
            ?: INITIAL_BALANCE_COINS

    fun recordTransaction(
        entityManager: EntityManager,
        playerId: UUID,
        transactionType: String,
        amountCoins: Long,
        operationReference: UUID,
        now: Instant,
    ): WalletTransactionJpaEntity {
        val tx = WalletTransactionJpaEntity().apply {
            id = UUID.randomUUID()
            this.playerId = playerId
            this.transactionType = transactionType
            this.amountCoins = amountCoins
            this.operationReference = operationReference
            createdAt = now
        }
        entityManager.persist(tx)
        return tx
    }
}
