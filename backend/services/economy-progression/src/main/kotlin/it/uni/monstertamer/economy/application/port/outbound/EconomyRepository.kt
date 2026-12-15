package it.uni.monstertamer.economy.application.port.outbound

import it.uni.monstertamer.economy.domain.model.DailyBonusClaim
import it.uni.monstertamer.economy.domain.model.DailyBonusRule
import it.uni.monstertamer.economy.domain.model.PlayerStreak
import java.time.Instant
import java.time.LocalDate
import java.util.UUID

interface DailyBonusRules {
    fun rule(): DailyBonusRule
}

data class StoredDailyBonusClaim(
    val claim: DailyBonusClaim,
    val requestFingerprint: String,
    val responseBalanceCoins: Long,
    val alreadyClaimed: Boolean,
)

data class DailyBonusReadSnapshot(
    val walletBalanceCoins: Long,
    val playerStreak: PlayerStreak?,
    val claimToday: DailyBonusClaim?,
    val claimedDatesThisMonth: List<LocalDate>,
)

interface EconomyRepository {
    fun walletBalance(playerId: UUID): Long

    fun dailyBonusSnapshot(
        playerId: UUID,
        gameDate: LocalDate,
        monthStart: LocalDate,
        nextMonthStart: LocalDate,
    ): DailyBonusReadSnapshot

    fun createAndLockWallet(playerId: UUID, now: Instant)

    fun findClaimByIdempotencyKey(playerId: UUID, idempotencyKey: String): StoredDailyBonusClaim?

    fun findClaimForDate(playerId: UUID, gameDate: LocalDate): DailyBonusClaim?

    fun findPlayerStreak(playerId: UUID): PlayerStreak?

    fun recordDailyBonusClaim(
        playerId: UUID,
        claim: DailyBonusClaim,
        idempotencyKey: String,
        requestFingerprint: String,
        now: Instant,
    ): Long

    fun recordIdempotencyKey(
        playerId: UUID,
        claim: DailyBonusClaim,
        idempotencyKey: String,
        requestFingerprint: String,
        responseBalanceCoins: Long,
        alreadyClaimed: Boolean,
        now: Instant,
    )
}
