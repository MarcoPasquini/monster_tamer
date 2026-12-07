package it.uni.monstertamer.economy.adapter.outbound.persistence.repository

import it.uni.monstertamer.economy.application.port.outbound.DailyBonusReadSnapshot
import it.uni.monstertamer.economy.application.port.outbound.EconomyRepository
import it.uni.monstertamer.economy.application.port.outbound.StoredDailyBonusClaim
import it.uni.monstertamer.economy.domain.model.DailyBonusClaim
import it.uni.monstertamer.economy.domain.model.PlayerStreak
import jakarta.enterprise.context.ApplicationScoped
import jakarta.persistence.EntityManager
import java.sql.Date
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneOffset
import java.util.UUID

@ApplicationScoped
class JpaEconomyRepository(
    private val entityManager: EntityManager,
) : EconomyRepository {
    override fun walletBalance(playerId: UUID): Long =
        entityManager.createNativeQuery(
            "SELECT balance_coins FROM economy_progression.wallets WHERE player_id = :playerId",
        )
            .setParameter("playerId", playerId)
            .resultList
            .firstOrNull()
            ?.let(::asLong)
            ?: INITIAL_BALANCE_COINS

    override fun dailyBonusSnapshot(
        playerId: UUID,
        gameDate: LocalDate,
        monthStart: LocalDate,
        nextMonthStart: LocalDate,
    ): DailyBonusReadSnapshot {
        val claimedDates = entityManager.createNativeQuery(
            """
                SELECT game_date
                FROM economy_progression.daily_bonus_claims
                WHERE player_id = :playerId
                  AND game_date >= :monthStart
                  AND game_date < :nextMonthStart
                ORDER BY game_date
            """.trimIndent(),
        )
            .setParameter("playerId", playerId)
            .setParameter("monthStart", monthStart)
            .setParameter("nextMonthStart", nextMonthStart)
            .resultList
            .map(::asLocalDate)

        return DailyBonusReadSnapshot(
            walletBalanceCoins = walletBalance(playerId),
            playerStreak = findPlayerStreak(playerId),
            claimToday = findClaimForDate(playerId, gameDate),
            claimedDatesThisMonth = claimedDates,
        )
    }

    override fun createAndLockWallet(playerId: UUID, now: Instant) {
        entityManager.createNativeQuery(
            """
                INSERT INTO economy_progression.wallets
                    (player_id, balance_coins, version, created_at, updated_at)
                VALUES (:playerId, :initialBalanceCoins, :initialWalletVersion, :now, :now)
                ON CONFLICT (player_id) DO NOTHING
            """.trimIndent(),
        )
            .setParameter("playerId", playerId)
            .setParameter("initialBalanceCoins", INITIAL_BALANCE_COINS)
            .setParameter("initialWalletVersion", INITIAL_WALLET_VERSION)
            .setParameter("now", now.toOffsetDateTime())
            .executeUpdate()

        entityManager.createNativeQuery(
            "SELECT player_id FROM economy_progression.wallets WHERE player_id = :playerId FOR UPDATE",
        )
            .setParameter("playerId", playerId)
            .singleResult
    }

    override fun findClaimByIdempotencyKey(playerId: UUID, idempotencyKey: String): StoredDailyBonusClaim? {
        val row = entityManager.createNativeQuery(
            """
                SELECT c.id, c.game_date, c.streak_days, c.amount_coins,
                       i.request_fingerprint, i.response_balance_coins
                FROM economy_progression.economy_idempotency_records i
                JOIN economy_progression.daily_bonus_claims c ON c.id = i.claim_id
                WHERE i.player_id = :playerId
                  AND i.operation_type = :operationType
                  AND i.idempotency_key = :idempotencyKey
            """.trimIndent(),
        )
            .setParameter("playerId", playerId)
            .setParameter("operationType", CLAIM_OPERATION)
            .setParameter("idempotencyKey", idempotencyKey)
            .resultList
            .firstOrNull()
            ?.asRow()
            ?: return null

        return StoredDailyBonusClaim(
            claim = row.toClaim(),
            requestFingerprint = row[4].toString(),
            responseBalanceCoins = asLong(row[5]),
        )
    }

    override fun findClaimForDate(playerId: UUID, gameDate: LocalDate): DailyBonusClaim? {
        val row = entityManager.createNativeQuery(
            """
                SELECT id, game_date, streak_days, amount_coins
                FROM economy_progression.daily_bonus_claims
                WHERE player_id = :playerId AND game_date = :gameDate
            """.trimIndent(),
        )
            .setParameter("playerId", playerId)
            .setParameter("gameDate", gameDate)
            .resultList
            .firstOrNull()
            ?.asRow()
            ?: return null
        return row.toClaim()
    }

    override fun findPlayerStreak(playerId: UUID): PlayerStreak? {
        val row = entityManager.createNativeQuery(
            """
                SELECT current_streak, last_game_date
                FROM economy_progression.player_streaks
                WHERE player_id = :playerId
            """.trimIndent(),
        )
            .setParameter("playerId", playerId)
            .resultList
            .firstOrNull()
            ?.asRow()
            ?: return null
        return PlayerStreak(
            currentStreak = asLong(row[0]).toInt(),
            lastGameDate = asLocalDate(row[1]),
        )
    }

    override fun recordDailyBonusClaim(
        playerId: UUID,
        claim: DailyBonusClaim,
        idempotencyKey: String,
        requestFingerprint: String,
        now: Instant,
    ): Long {
        val transactionId = UUID.randomUUID()
        val timestamp = now.toOffsetDateTime()
        entityManager.createNativeQuery(
            """
                INSERT INTO economy_progression.wallet_transactions
                    (id, player_id, transaction_type, amount_coins, operation_reference, created_at)
                VALUES (:id, :playerId, :transactionType, :amountCoins, :claimId, :createdAt)
            """.trimIndent(),
        )
            .setParameter("id", transactionId)
            .setParameter("playerId", playerId)
            .setParameter("transactionType", DAILY_BONUS_TRANSACTION_TYPE)
            .setParameter("amountCoins", claim.amountCoins)
            .setParameter("claimId", claim.id)
            .setParameter("createdAt", timestamp)
            .executeUpdate()

        entityManager.createNativeQuery(
            """
                INSERT INTO economy_progression.daily_bonus_claims
                    (id, player_id, game_date, streak_days, amount_coins, wallet_transaction_id, created_at)
                VALUES (:id, :playerId, :gameDate, :streakDays, :amountCoins, :transactionId, :createdAt)
            """.trimIndent(),
        )
            .setParameter("id", claim.id)
            .setParameter("playerId", playerId)
            .setParameter("gameDate", claim.gameDate)
            .setParameter("streakDays", claim.streakDays)
            .setParameter("amountCoins", claim.amountCoins)
            .setParameter("transactionId", transactionId)
            .setParameter("createdAt", timestamp)
            .executeUpdate()

        entityManager.createNativeQuery(
            """
                UPDATE economy_progression.wallets
                SET balance_coins = balance_coins + :amountCoins,
                    version = version + :versionIncrement,
                    updated_at = :updatedAt
                WHERE player_id = :playerId
            """.trimIndent(),
        )
            .setParameter("amountCoins", claim.amountCoins)
            .setParameter("versionIncrement", WALLET_VERSION_INCREMENT)
            .setParameter("updatedAt", timestamp)
            .setParameter("playerId", playerId)
            .executeUpdate()

        entityManager.createNativeQuery(
            """
                INSERT INTO economy_progression.player_streaks
                    (player_id, current_streak, last_game_date, updated_at)
                VALUES (:playerId, :streakDays, :gameDate, :updatedAt)
                ON CONFLICT (player_id) DO UPDATE
                SET current_streak = EXCLUDED.current_streak,
                    last_game_date = EXCLUDED.last_game_date,
                    updated_at = EXCLUDED.updated_at
            """.trimIndent(),
        )
            .setParameter("playerId", playerId)
            .setParameter("streakDays", claim.streakDays)
            .setParameter("gameDate", claim.gameDate)
            .setParameter("updatedAt", timestamp)
            .executeUpdate()

        val newBalance = walletBalance(playerId)
        recordIdempotencyKey(
            playerId = playerId,
            claim = claim,
            idempotencyKey = idempotencyKey,
            requestFingerprint = requestFingerprint,
            responseBalanceCoins = newBalance,
            now = now,
        )
        return newBalance
    }

    override fun recordIdempotencyKey(
        playerId: UUID,
        claim: DailyBonusClaim,
        idempotencyKey: String,
        requestFingerprint: String,
        responseBalanceCoins: Long,
        now: Instant,
    ) {
        entityManager.createNativeQuery(
            """
                INSERT INTO economy_progression.economy_idempotency_records
                    (player_id, operation_type, idempotency_key, request_fingerprint,
                     claim_id, response_balance_coins, created_at)
                VALUES (:playerId, :operationType, :idempotencyKey, :requestFingerprint,
                        :claimId, :responseBalanceCoins, :createdAt)
            """.trimIndent(),
        )
            .setParameter("playerId", playerId)
            .setParameter("operationType", CLAIM_OPERATION)
            .setParameter("idempotencyKey", idempotencyKey)
            .setParameter("requestFingerprint", requestFingerprint)
            .setParameter("claimId", claim.id)
            .setParameter("responseBalanceCoins", responseBalanceCoins)
            .setParameter("createdAt", now.toOffsetDateTime())
            .executeUpdate()
    }

    private fun Array<*>.toClaim(): DailyBonusClaim = DailyBonusClaim(
        id = rowUuid(this[0]),
        gameDate = asLocalDate(this[1]),
        streakDays = asLong(this[2]).toInt(),
        amountCoins = asLong(this[3]),
    )

    private fun Any.asRow(): Array<*> = this as? Array<*>
        ?: throw IllegalStateException("Expected a row from the Economy database")

    private fun rowUuid(value: Any?): UUID = when (value) {
        is UUID -> value
        is String -> UUID.fromString(value)
        else -> throw IllegalStateException("Expected a UUID from the Economy database")
    }

    private fun asLong(value: Any?): Long = (value as? Number)?.toLong()
        ?: throw IllegalStateException("Expected an integer from the Economy database")

    private fun asLocalDate(value: Any?): LocalDate = when (value) {
        is LocalDate -> value
        is Date -> value.toLocalDate()
        else -> throw IllegalStateException("Expected a date from the Economy database")
    }

    private fun Instant.toOffsetDateTime(): OffsetDateTime = atOffset(ZoneOffset.UTC)

    companion object {
        private const val INITIAL_BALANCE_COINS = 0L
        private const val INITIAL_WALLET_VERSION = 0L
        private const val WALLET_VERSION_INCREMENT = 1L
        private const val DAILY_BONUS_TRANSACTION_TYPE = "DAILY_BONUS"
        private const val CLAIM_OPERATION = "DAILY_BONUS_CLAIM"
    }
}
