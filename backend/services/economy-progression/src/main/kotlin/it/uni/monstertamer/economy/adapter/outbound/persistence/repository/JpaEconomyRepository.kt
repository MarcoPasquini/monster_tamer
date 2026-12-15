package it.uni.monstertamer.economy.adapter.outbound.persistence.repository

import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.DailyBonusClaimJpaEntity
import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.EconomyIdempotencyRecordId
import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.EconomyIdempotencyRecordJpaEntity
import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.PlayerStreakJpaEntity
import it.uni.monstertamer.economy.adapter.outbound.persistence.entity.WalletJpaEntity
import it.uni.monstertamer.economy.adapter.outbound.persistence.mapper.EconomyPersistenceMapper
import it.uni.monstertamer.economy.application.port.outbound.DailyBonusReadSnapshot
import it.uni.monstertamer.economy.application.port.outbound.EconomyRepository
import it.uni.monstertamer.economy.application.port.outbound.StoredDailyBonusClaim
import it.uni.monstertamer.economy.domain.model.DailyBonusClaim
import it.uni.monstertamer.economy.domain.model.PlayerStreak
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import jakarta.persistence.LockModeType
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

@ApplicationScoped
class JpaEconomyRepository(
    private val entityManager: EntityManager,
) : EconomyRepository {
    override fun walletBalance(playerId: UUID): Long =
        WalletPersistenceSupport.walletBalance(entityManager, playerId)

    override fun dailyBonusSnapshot(
        playerId: UUID,
        gameDate: LocalDate,
        monthStart: LocalDate,
        nextMonthStart: LocalDate,
    ): DailyBonusReadSnapshot {
        val claimedDates = entityManager.createQuery(
            """
                SELECT c.gameDate
                FROM DailyBonusClaimJpaEntity c
                WHERE c.playerId = :playerId
                  AND c.gameDate >= :monthStart
                  AND c.gameDate < :nextMonthStart
                ORDER BY c.gameDate ASC
            """.trimIndent(),
            LocalDate::class.java,
        )
            .setParameter("playerId", playerId)
            .setParameter("monthStart", monthStart)
            .setParameter("nextMonthStart", nextMonthStart)
            .resultList

        return DailyBonusReadSnapshot(
            walletBalanceCoins = walletBalance(playerId),
            playerStreak = findPlayerStreak(playerId),
            claimToday = findClaimForDate(playerId, gameDate),
            claimedDatesThisMonth = claimedDates,
        )
    }

    override fun createAndLockWallet(playerId: UUID, now: Instant) {
        WalletPersistenceSupport.createAndLockWallet(entityManager, playerId, now)
    }

    override fun findClaimByIdempotencyKey(playerId: UUID, idempotencyKey: String): StoredDailyBonusClaim? {
        val record = entityManager.find(
            EconomyIdempotencyRecordJpaEntity::class.java,
            EconomyIdempotencyRecordId(playerId, CLAIM_OPERATION, idempotencyKey),
        ) ?: return null
        val claim = entityManager.find(DailyBonusClaimJpaEntity::class.java, record.claimId)
            ?: throw IllegalStateException("Daily bonus claim ${record.claimId} referenced by idempotency record is missing")
        return StoredDailyBonusClaim(
            claim = EconomyPersistenceMapper.toDomain(claim),
            requestFingerprint = record.requestFingerprint,
            responseBalanceCoins = record.responseBalanceCoins,
            alreadyClaimed = record.alreadyClaimed,
        )
    }

    override fun findClaimForDate(playerId: UUID, gameDate: LocalDate): DailyBonusClaim? =
        entityManager.createQuery(
            """
                SELECT c
                FROM DailyBonusClaimJpaEntity c
                WHERE c.playerId = :playerId AND c.gameDate = :gameDate
            """.trimIndent(),
            DailyBonusClaimJpaEntity::class.java,
        )
            .setParameter("playerId", playerId)
            .setParameter("gameDate", gameDate)
            .resultList
            .firstOrNull()
            ?.let(EconomyPersistenceMapper::toDomain)

    override fun findPlayerStreak(playerId: UUID): PlayerStreak? =
        entityManager.find(PlayerStreakJpaEntity::class.java, playerId)
            ?.let(EconomyPersistenceMapper::toDomain)

    override fun recordDailyBonusClaim(
        playerId: UUID,
        claim: DailyBonusClaim,
        idempotencyKey: String,
        requestFingerprint: String,
        now: Instant,
    ): Long {
        val wallet = entityManager.find(WalletJpaEntity::class.java, playerId, LockModeType.PESSIMISTIC_WRITE)
            ?: WalletPersistenceSupport.createAndLockWallet(entityManager, playerId, now)
        val transaction = WalletPersistenceSupport.recordTransaction(
            entityManager = entityManager,
            playerId = playerId,
            transactionType = DAILY_BONUS_TRANSACTION_TYPE,
            amountCoins = claim.amountCoins,
            operationReference = claim.id,
            now = now,
        )
        val claimEntity = DailyBonusClaimJpaEntity().apply {
            id = claim.id
            this.playerId = playerId
            gameDate = claim.gameDate
            streakDays = claim.streakDays
            amountCoins = claim.amountCoins
            walletTransactionId = transaction.id
            createdAt = now
        }
        entityManager.persist(claimEntity)

        wallet.balanceCoins = Math.addExact(wallet.balanceCoins, claim.amountCoins)
        wallet.version += WALLET_VERSION_INCREMENT
        wallet.updatedAt = now

        val existingStreak = entityManager.find(PlayerStreakJpaEntity::class.java, playerId)
        if (existingStreak != null) {
            existingStreak.currentStreak = claim.streakDays
            existingStreak.lastGameDate = claim.gameDate
            existingStreak.updatedAt = now
        } else {
            entityManager.persist(
                PlayerStreakJpaEntity().apply {
                    this.playerId = playerId
                    currentStreak = claim.streakDays
                    lastGameDate = claim.gameDate
                    updatedAt = now
                },
            )
        }

        recordIdempotencyKey(
            playerId = playerId,
            claim = claim,
            idempotencyKey = idempotencyKey,
            requestFingerprint = requestFingerprint,
            responseBalanceCoins = wallet.balanceCoins,
            alreadyClaimed = false,
            now = now,
        )
        entityManager.flush()
        return wallet.balanceCoins
    }

    override fun recordIdempotencyKey(
        playerId: UUID,
        claim: DailyBonusClaim,
        idempotencyKey: String,
        requestFingerprint: String,
        responseBalanceCoins: Long,
        alreadyClaimed: Boolean,
        now: Instant,
    ) {
        entityManager.persist(
            EconomyIdempotencyRecordJpaEntity().apply {
                id = EconomyIdempotencyRecordId(playerId, CLAIM_OPERATION, idempotencyKey)
                this.requestFingerprint = requestFingerprint
                claimId = claim.id
                this.responseBalanceCoins = responseBalanceCoins
                this.alreadyClaimed = alreadyClaimed
                createdAt = now
            },
        )
    }

    companion object {
        private const val WALLET_VERSION_INCREMENT = 1L
        private const val DAILY_BONUS_TRANSACTION_TYPE = "DAILY_BONUS"
        private const val CLAIM_OPERATION = "DAILY_BONUS_CLAIM"
    }
}
